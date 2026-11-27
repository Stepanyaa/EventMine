package ru.stepanyaa.eventmine;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import ru.stepanyaa.eventmine.platform.PlatformTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class TreasureHuntHandler implements Listener {
    private final EventMinePlugin plugin;
    private final Random random = ThreadLocalRandom.current();
    private final Map<Location, BlockState> originalBlocks = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, Entity> displayEntities = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile Location eventCenter;
    private volatile Location shulkerBlockLoc;
    private volatile UUID hitsDisplayUUID;
    private volatile UUID timeDisplayUUID;
    private volatile PlatformTask timerTask;
    private volatile long respawnTimeLeft;
    private volatile long eventDurationLeft;
    private volatile int remainingHits;
    private volatile boolean isFinishing;
    private volatile String lastHitterName;
    private final java.util.Set<Chunk> eventChunks = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Chunk, Boolean>());
    private volatile PlatformTask dropTask;
    private volatile int spawnAttempts;
    private volatile PlatformTask spawnRetryTask;

    public TreasureHuntHandler(EventMinePlugin plugin) {
        this.plugin = plugin;
    }

    public void onDisable() {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
        cleanupEvent();
    }

    private String path() {
        return "events.treasure_hunt.";
    }

    public void startRespawnTimer() {
        if (isActive() || isFinishing || (timerTask != null && !timerTask.isCancelled())) return;
        respawnTimeLeft = Math.max(0L, plugin.getConfig().getLong(path() + "respawn-time", 3600L));
        long warningSeconds = Math.max(0L, plugin.getConfig().getLong(path() + "broadcast-before", 60L));
        timerTask = plugin.getPlatform().runGlobalTimer(() -> {
            if (eventCenter != null) {
                if (timerTask != null) timerTask.cancel();
                timerTask = null;
                return;
            }
            if (Bukkit.getOnlinePlayers().isEmpty()) return;
            if (respawnTimeLeft <= 0L) {
                if (timerTask != null) timerTask.cancel();
                timerTask = null;
                spawnEvent();
                return;
            }
            if (respawnTimeLeft == warningSeconds) {
                Map<String, String> placeholders = new HashMap<>();
                placeholders.put("event", getEventName());
                placeholders.put("time", formatTime(respawnTimeLeft));
                plugin.getMessages().broadcast("upcoming", placeholders);
            }
            respawnTimeLeft--;
        }, 0L, 20L);
    }

    private void startEventTimer() {
        eventDurationLeft = Math.max(1L, plugin.getConfig().getLong(path() + "duration", 1800L));
        if (timerTask != null) timerTask.cancel();
        timerTask = plugin.getPlatform().runRegionTimer(eventCenter, () -> {
            if (eventCenter == null || isFinishing) {
                if (timerTask != null) timerTask.cancel();
                timerTask = null;
                return;
            }
            eventDurationLeft--;
            String display = plugin.getConfig().getString("display.treasure.time", "&eTime: &b%time%");
            updateDisplay(timeDisplayUUID, display.replace("%time%", formatTime(eventDurationLeft)));
            if (eventDurationLeft <= 0L) finishEvent(false);
        }, 20L, 20L);
    }

    private void spawnEvent() {
        if (Bukkit.getWorlds().isEmpty()) {
            plugin.getLogger().severe("Cannot spawn the treasure event: no worlds are loaded.");
            return;
        }
        String worldName = plugin.getConfig().getString(path() + "world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            world = Bukkit.getWorlds().get(0);
            plugin.getLogger().warning("World '" + worldName + "' is not loaded. Using '" + world.getName() + "'.");
        }
        boolean randomSpawn = plugin.getConfig().getBoolean(path() + "random-spawn.enabled", true);
        int radius = Math.max(1, Math.min(1000000, plugin.getConfig().getInt(path() + "random-spawn.radius", 3000)));
        int x = randomSpawn ? plugin.getConfig().getInt(path() + "random-spawn.center-x", 0) + random.nextInt(radius * 2 + 1) - radius
                : plugin.getConfig().getInt(path() + "fixed-location.x", 200);
        int z = randomSpawn ? plugin.getConfig().getInt(path() + "random-spawn.center-z", 0) + random.nextInt(radius * 2 + 1) - radius
                : plugin.getConfig().getInt(path() + "fixed-location.z", 200);
        int anchorY = randomSpawn ? plugin.getConfig().getInt(path() + "random-spawn.min-y", 60)
                : plugin.getConfig().getInt(path() + "fixed-location.y", 80);
        Location anchor = new Location(world, x + 0.5, anchorY, z + 0.5);
        final World targetWorld = world;
        final boolean useRandom = randomSpawn;
        plugin.getPlatform().runRegion(anchor, () -> spawnEventAt(targetWorld, x, z, useRandom));
    }

    private void spawnEventAt(World world, int x, int z, boolean randomSpawn) {
        cleanupEvent();
        respawnTimeLeft = 0L;
        eventCenter = randomSpawn ? findRandomLocation(world, x, z) : getFixedLocation(world);
        if (eventCenter == null) {
            int maximumAttempts = Math.max(1, plugin.getConfig().getInt(path() + "random-spawn.max-attempts", 12));
            spawnAttempts++;
            if (randomSpawn && spawnAttempts < maximumAttempts) {
                plugin.getLogger().warning("No safe Treasure Hunt location found. Retrying (" + spawnAttempts + "/" + maximumAttempts + ").");
                if (spawnRetryTask != null) spawnRetryTask.cancel();
                spawnRetryTask = plugin.getPlatform().runGlobalLater(() -> {
                    spawnRetryTask = null;
                    spawnEvent();
                }, 40L);
            } else {
                spawnAttempts = 0;
                plugin.getLogger().warning("Could not find a safe location for the Treasure Hunt event after " + maximumAttempts + " attempts.");
                startRespawnTimer();
            }
            return;
        }
        spawnAttempts = 0;
        generateStructure(eventCenter);
        ConfigurationSection offset = plugin.getConfig().getConfigurationSection(path() + "shulker.offset");
        int offsetX = offset == null ? 0 : offset.getInt("x", 0);
        int offsetY = offset == null ? 3 : offset.getInt("y", 3);
        int offsetZ = offset == null ? 0 : offset.getInt("z", 0);
        shulkerBlockLoc = eventCenter.clone().add(offsetX, offsetY, offsetZ);
        startEventTimer();
        setupShulker(shulkerBlockLoc);
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("event", getEventName());
        placeholders.put("x", String.valueOf(eventCenter.getBlockX()));
        placeholders.put("y", String.valueOf(eventCenter.getBlockY()));
        placeholders.put("z", String.valueOf(eventCenter.getBlockZ()));
        plugin.getMessages().broadcast("spawned", placeholders);
        Sound spawnSound = getConfiguredSound("sounds.spawn", Sound.ENTITY_WITHER_SPAWN);
        float volume = (float) plugin.getConfig().getDouble(path() + "sounds.volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble(path() + "sounds.pitch", 1.0);
        plugin.getPlatform().executeGlobal(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.getPlatform().runEntity(player, () -> player.playSound(player.getLocation(), spawnSound, volume, pitch));
            }
        });
    }

    private void generateStructure(Location center) {
        int radius = Math.max(2, plugin.getConfig().getInt(path() + "structure.radius", 4));
        int clearHeight = Math.max(1, plugin.getConfig().getInt(path() + "structure.clear-height", 5));
        for (int y = 0; y <= clearHeight; y++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    Location location = center.clone().add(x, y, z);
                    runAtBlock(location, () -> {
                        rememberBlockNow(location);
                        location.getBlock().setType(Material.AIR, false);
                    });
                }
            }
        }

        List<Material> baseMaterials = new ArrayList<>();
        for (String name : plugin.getConfig().getStringList(path() + "structure.base-materials")) {
            Material material = Material.matchMaterial(name);
            if (material != null && material.isBlock()) {
                baseMaterials.add(material);
            }
        }
        if (baseMaterials.isEmpty()) {
            baseMaterials.add(Material.STONE_BRICKS);
        }

        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                if (Math.abs(x) == radius && Math.abs(z) == radius) {
                    continue;
                }
                saveAndSetBlock(center.clone().add(x, 0, z), randomMaterial(baseMaterials));
            }
        }

        if (plugin.getConfig().getBoolean(path() + "structure.corner-pillars", true)) {
            int[][] corners = {{-radius + 1, -radius + 1}, {-radius + 1, radius - 1},
                    {radius - 1, -radius + 1}, {radius - 1, radius - 1}};
            for (int[] corner : corners) {
                int pillarHeight = 2 + random.nextInt(3);
                for (int y = 1; y <= pillarHeight; y++) {
                    Location pillar = center.clone().add(corner[0], y, corner[1]);
                    saveAndSetBlock(pillar, randomMaterial(baseMaterials));
                    if (y == pillarHeight && plugin.getConfig().getBoolean(
                            path() + "structure.decorations.enabled", true)) {
                        saveAndSetBlock(pillar.clone().add(0, 1, 0), getDecorationMaterial());
                    }
                }
            }
        }

        ConfigurationSection decorations = plugin.getConfig().getConfigurationSection(path() + "structure.decorations");
        if (decorations != null && decorations.getBoolean("enabled", true)) {
            int amount = Math.max(0, decorations.getInt("amount", 10));
            Material material = Material.matchMaterial(decorations.getString("material", "JUNGLE_LEAVES"));
            if (material != null && material.isBlock()) {
                for (int index = 0; index < amount; index++) {
                    int x = random.nextInt(radius * 2 + 1) - radius;
                    int z = random.nextInt(radius * 2 + 1) - radius;
                    final Location location = center.clone().add(x, 1, z);
                    if (x != 0 || z != 0) {
                        runAtBlock(location, () -> {
                            if (location.getBlock().getType() == Material.AIR) saveAndSetBlockNow(location, material);
                        });
                    }
                }
            }
        }
    }

    private Material randomMaterial(List<Material> materials) {
        return materials.get(random.nextInt(materials.size()));
    }

    private Material getDecorationMaterial() {
        Material material = Material.matchMaterial(plugin.getConfig().getString(
                path() + "structure.decorations.material", "JUNGLE_LEAVES"));
        return material != null && material.isBlock() ? material : Material.JUNGLE_LEAVES;
    }

    private void rememberBlockNow(Location location) {
        Location key = blockLocation(location);
        Chunk chunk = key.getChunk();
        if (eventChunks.add(chunk)) plugin.getPlatform().setChunkForceLoaded(chunk, true);
        originalBlocks.putIfAbsent(key, key.getBlock().getState());
    }

    private void saveAndSetBlock(Location location, Material material) {
        runAtBlock(location, () -> saveAndSetBlockNow(location, material));
    }

    private void saveAndSetBlockNow(Location location, Material material) {
        rememberBlockNow(location);
        location.getBlock().setType(material, false);
    }

    private void runAtBlock(Location location, Runnable action) {
        if (plugin.getPlatform().isFolia()) plugin.getPlatform().runRegion(location, action);
        else action.run();
    }

    private Location blockLocation(Location location) {
        return new Location(location.getWorld(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

    private void setupShulker(Location blockLocation) {
        remainingHits = Math.max(1, plugin.getConfig().getInt(path() + "shulker.hits", 100));
        Material shulkerMaterial = getShulkerMaterial();
        saveAndSetBlock(blockLocation, shulkerMaterial);
        Location displayLocation = blockLocation.clone().add(0.5, 1.5, 0.5);
        String hitsText = plugin.getConfig().getString("display.treasure.durability", "&eDurability: &c%amount%");
        String timeText = plugin.getConfig().getString("display.treasure.time", "&eTime: &b%time%");
        Runnable displaySetup = () -> {
            hitsDisplayUUID = spawnDisplay(displayLocation, hitsText.replace("%amount%", String.valueOf(remainingHits)));
            timeDisplayUUID = spawnDisplay(displayLocation.clone().add(0, 0.3, 0),
                    timeText.replace("%time%", formatTime(eventDurationLeft)));
        };
        if (plugin.getPlatform().isFolia()) plugin.getPlatform().runRegion(displayLocation, displaySetup);
        else displaySetup.run();
    }

    @EventHandler
    public void onShulkerBreak(BlockBreakEvent event) {
        if (eventCenter == null || isFinishing || event.isCancelled()) {
            return;
        }
        Block block = event.getBlock();
        if (shulkerBlockLoc == null || !blockLocation(block.getLocation()).equals(blockLocation(shulkerBlockLoc))) {
            return;
        }
        Material expected = getShulkerMaterial();
        if (block.getType() != expected) {
            return;
        }

        event.setCancelled(true);
        Player player = event.getPlayer();
        String requiredTool = plugin.getConfig().getString(path() + "shulker.required-tool", "PICKAXE");
        if (!hasRequiredTool(player, requiredTool)) {
            plugin.getMessages().send(player, "pickaxe-only");
            return;
        }

        lastHitterName = player.getName();
        remainingHits--;
        updateDisplay(hitsDisplayUUID, plugin.getConfig().getString("display.treasure.durability", "&eDurability: &c%amount%")
                .replace("%amount%", String.valueOf(Math.max(0, remainingHits))));
        player.playSound(player.getLocation(), getConfiguredSound("sounds.hit", Sound.BLOCK_RESPAWN_ANCHOR_CHARGE),
                (float) plugin.getConfig().getDouble(path() + "sounds.volume", 1.0),
                (float) plugin.getConfig().getDouble(path() + "sounds.pitch", 1.0));
        Location particleLocation = block.getLocation().clone().add(0.5, 0.5, 0.5);
        block.getWorld().spawnParticle(org.bukkit.Particle.CRIT, particleLocation, 8, 0.3, 0.3, 0.3, 0.05);

        if (remainingHits <= 0) {
            finishEvent(true);
        } else {
            plugin.getPlatform().runRegionLater(block.getLocation(), () -> {
                if (eventCenter != null && !isFinishing && shulkerBlockLoc != null) {
                    Material currentMaterial = Material.matchMaterial(plugin.getConfig().getString(path() + "shulker.material", "RESPAWN_ANCHOR"));
                    if (currentMaterial != null) block.setType(currentMaterial, false);
                }
            }, 1L);
        }
    }

    private Material getShulkerMaterial() {
        Material material = Material.matchMaterial(plugin.getConfig().getString(
                path() + "shulker.material", "RESPAWN_ANCHOR"));
        return material != null && material.isBlock() ? material : Material.RESPAWN_ANCHOR;
    }

    private boolean hasRequiredTool(Player player, String requiredTool) {
        if (requiredTool == null || requiredTool.trim().isEmpty() || requiredTool.equalsIgnoreCase("none")) {
            return true;
        }
        String heldItem = player.getInventory().getItemInMainHand().getType().name();
        if (requiredTool.equalsIgnoreCase("pickaxe")) {
            return heldItem.endsWith("_PICKAXE");
        }
        return heldItem.equalsIgnoreCase(requiredTool);
    }

    private void finishEvent(boolean success) {
        if (isFinishing) {
            return;
        }
        isFinishing = true;
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
        removeEntity(hitsDisplayUUID);
        removeEntity(timeDisplayUUID);
        hitsDisplayUUID = null;
        timeDisplayUUID = null;

        if (success) {
            plugin.getMessages().broadcast("treasure-found", Collections.singletonMap(
                    "player", getLastHitterName()));
            animateDropRewardsSequentially(shulkerBlockLoc);
        } else {
            plugin.getMessages().broadcast("timeout");
        }
        plugin.getMessages().broadcast("cleanup-start");
        plugin.getObsidianHandler().startRespawnTimer();

        Location cleanupLocation = eventCenter == null ? shulkerBlockLoc : eventCenter.clone();
        if (cleanupLocation != null) plugin.getPlatform().runRegionLater(cleanupLocation, this::cleanupEvent, 1200L);
    }

    private String getLastHitterName() {
        return lastHitterName == null ? "Player" : lastHitterName;
    }

    private void animateDropRewardsSequentially(Location location) {
        if (location == null || location.getWorld() == null) {
            plugin.getLogger().warning("Treasure drop location is unavailable.");
            return;
        }

        List<ItemStack> itemsToDrop = new ArrayList<>(plugin.getRewardManager("treasure").rollLoot());
        ConfigurationSection drops = plugin.getConfig().getConfigurationSection(path() + "drops");
        if (drops != null) {
            for (String key : drops.getKeys(false)) {
                ConfigurationSection itemSection = drops.getConfigurationSection(key);
                if (itemSection == null) {
                    continue;
                }
                double chance = Math.max(0.0, Math.min(100.0, itemSection.getDouble("chance", 0.0)));
                if (random.nextDouble() * 100.0 >= chance) {
                    continue;
                }
                String materialName = itemSection.getString("material", "GOLD_INGOT");
                Material material = Material.matchMaterial(materialName);
                if (material == null || !material.isItem()) {
                    plugin.getLogger().warning("Invalid treasure drop material at " + key + ": " + materialName);
                    continue;
                }
                int min = Math.max(1, itemSection.getInt("min", 1));
                int max = Math.max(min, itemSection.getInt("max", min));
                int amount = min + random.nextInt(max - min + 1);
                addStacks(itemsToDrop, material, amount);
            }
        }

        if (itemsToDrop.isEmpty()) {
            plugin.getLogger().warning("No treasure rewards were rolled. Check the configured drop chances.");
            return;
        }

        int interval = Math.max(1, plugin.getConfig().getInt(path() + "animation.interval-ticks", 8));
        double verticalVelocity = plugin.getConfig().getDouble(path() + "animation.vertical-velocity", 0.6);
        double horizontalVelocity = Math.max(0.0, plugin.getConfig().getDouble(path() + "animation.horizontal-velocity", 0.15));
        Sound dropSound = getConfiguredSound("sounds.drop", Sound.ENTITY_ITEM_PICKUP);
        float volume = (float) plugin.getConfig().getDouble(path() + "sounds.volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble(path() + "sounds.pitch", 1.0);

        if (dropTask != null) {
            dropTask.cancel();
        }
        final int[] rewardIndex = {0};
        dropTask = plugin.getPlatform().runRegionTimer(location, () -> {
            if (rewardIndex[0] >= itemsToDrop.size() || location.getWorld() == null) {
                if (dropTask != null) dropTask.cancel();
                dropTask = null;
                return;
            }
            ItemStack stack = itemsToDrop.get(rewardIndex[0]++);
            Location dropLocation = location.clone().add(0.5, 1.0, 0.5);
            Item droppedItem = location.getWorld().dropItem(dropLocation, stack);
            Vector velocity = new Vector((random.nextDouble() - 0.5) * horizontalVelocity, verticalVelocity,
                    (random.nextDouble() - 0.5) * horizontalVelocity);
            plugin.getPlatform().runEntity(droppedItem, () -> droppedItem.setVelocity(velocity));
            location.getWorld().playSound(location, dropSound, volume, pitch);
        }, 0L, interval);
    }

    private void addStacks(List<ItemStack> output, Material material, int amount) {
        int maxStack = Math.max(1, material.getMaxStackSize());
        int remaining = amount;
        while (remaining > 0) {
            int current = Math.min(maxStack, remaining);
            output.add(new ItemStack(material, current));
            remaining -= current;
        }
    }

    private void cleanupEvent() {
        if (dropTask != null) {
            dropTask.cancel();
            dropTask = null;
        }
        removeEntity(hitsDisplayUUID);
        removeEntity(timeDisplayUUID);
        hitsDisplayUUID = null;
        timeDisplayUUID = null;

        for (BlockState state : originalBlocks.values()) {
            Location stateLocation = state.getLocation();
            plugin.getPlatform().runRegion(stateLocation, () -> state.update(true, false));
        }
        originalBlocks.clear();

        for (Chunk chunk : eventChunks) {
            plugin.getPlatform().setChunkForceLoaded(chunk, false);
        }
        eventChunks.clear();
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
        eventCenter = null;
        shulkerBlockLoc = null;
        remainingHits = 0;
        lastHitterName = null;
        isFinishing = false;
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (eventCenter == null || plugin.hasAdminPermission(event.getPlayer())) {
            return;
        }
        double radius = Math.max(0.0, plugin.getConfig().getDouble(path() + "protection.no-build-radius",
                plugin.getConfig().getDouble(path() + "protection.radius", 20)));
        if (isInRadius(event.getBlock().getLocation(), radius)) {
            event.setCancelled(true);
            plugin.getMessages().send(event.getPlayer(), "treasure-block-place-denied");
        }
    }

    @EventHandler
    public void onBlockBreakOther(BlockBreakEvent event) {
        if (eventCenter == null || plugin.hasAdminPermission(event.getPlayer())) {
            return;
        }
        if (!isFinishing && shulkerBlockLoc != null
                && blockLocation(event.getBlock().getLocation()).equals(blockLocation(shulkerBlockLoc))) {
            return;
        }
        double radius = Math.max(0.0, plugin.getConfig().getDouble(path() + "protection.no-break-radius",
                plugin.getConfig().getDouble(path() + "protection.radius", 20)));
        if (isInRadius(event.getBlock().getLocation(), radius)) {
            event.setCancelled(true);
            plugin.getMessages().send(event.getPlayer(), "treasure-block-break-denied");
        }
    }

    private boolean isInRadius(Location location, double radius) {
        return eventCenter != null && location.getWorld() != null
                && location.getWorld().equals(eventCenter.getWorld())
                && location.distanceSquared(eventCenter) <= radius * radius;
    }

    private UUID spawnDisplay(Location location, String text) {
        String colored = plugin.getMessages().colorize(text);
        try {
            EntityType type = EntityType.valueOf("TEXT_DISPLAY");
            Entity display = location.getWorld().spawnEntity(location, type);
            Class<?> textDisplayClass = Class.forName("org.bukkit.entity.TextDisplay");
            textDisplayClass.getMethod("setText", String.class).invoke(display, colored);
            try {
                Class<?> billboardClass = Class.forName("org.bukkit.entity.Display$Billboard");
                Object center = billboardClass.getMethod("valueOf", String.class).invoke(null, "CENTER");
                Class<?> displayClass = Class.forName("org.bukkit.entity.Display");
                displayClass.getMethod("setBillboard", billboardClass).invoke(display, center);
            } catch (ReflectiveOperationException exception) {
                plugin.getLogger().fine("TextDisplay billboard settings are unavailable: " + exception.getMessage());
            }
            UUID uuid = display.getUniqueId();
            displayEntities.put(uuid, display);
            return uuid;
        } catch (ReflectiveOperationException | IllegalArgumentException exception) {
            plugin.getLogger().fine("TextDisplay is not supported; using ArmorStand fallback.");
        }
        ArmorStand stand = (ArmorStand) location.getWorld().spawnEntity(location, EntityType.ARMOR_STAND);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setMarker(true);
        stand.setCustomName(colored);
        stand.setCustomNameVisible(true);
        UUID uuid = stand.getUniqueId();
        displayEntities.put(uuid, stand);
        return uuid;
    }

    private void updateDisplay(UUID uuid, String text) {
        if (uuid == null) return;
        Entity entity = displayEntities.get(uuid);
        if (entity == null) return;
        String colored = plugin.getMessages().colorize(text);
        plugin.getPlatform().runEntity(entity, () -> {
            try {
                Class<?> textDisplayClass = Class.forName("org.bukkit.entity.TextDisplay");
                textDisplayClass.getMethod("setText", String.class).invoke(entity, colored);
            } catch (ReflectiveOperationException exception) {
                if (entity instanceof ArmorStand) ((ArmorStand) entity).setCustomName(colored);
            }
        });
    }

    private void removeEntity(UUID uuid) {
        if (uuid == null) return;
        Entity entity = displayEntities.remove(uuid);
        if (entity != null) plugin.getPlatform().runEntity(entity, () -> {
            if (entity.isValid()) entity.remove();
        });
    }

    private Location findRandomLocation(World world, int candidateX, int candidateZ) {
        int radius = Math.max(1, Math.min(1000000, plugin.getConfig().getInt(path() + "random-spawn.radius", 3000)));
        int minY = plugin.getConfig().getInt(path() + "random-spawn.min-y", 60);
        int maxY = plugin.getConfig().getInt(path() + "random-spawn.max-y", 120);
        if (minY > maxY) { int swap = minY; minY = maxY; maxY = swap; }
        int attempts = plugin.getPlatform().isFolia() ? 1 : 32;
        for (int attempt = 0; attempt < attempts; attempt++) {
            int x = attempt == 0 ? candidateX : plugin.getConfig().getInt(path() + "random-spawn.center-x", 0) + random.nextInt(radius * 2 + 1) - radius;
            int z = attempt == 0 ? candidateZ : plugin.getConfig().getInt(path() + "random-spawn.center-z", 0) + random.nextInt(radius * 2 + 1) - radius;
            int surfaceY = world.getHighestBlockYAt(x, z);
            org.bukkit.block.Block floor = world.getBlockAt(x, surfaceY, z);
            org.bukkit.block.Block feet = world.getBlockAt(x, surfaceY + 1, z);
            org.bukkit.block.Block head = world.getBlockAt(x, surfaceY + 2, z);
            if (floor.getType().isSolid() && !floor.isLiquid() && feet.isPassable() && head.isPassable()) {
                int structureRadius = Math.max(2, plugin.getConfig().getInt(path() + "structure.radius", 4));
                int clearHeight = Math.max(1, plugin.getConfig().getInt(path() + "structure.clear-height", 5));
                if (surfaceY < minY || surfaceY > maxY || surfaceY + clearHeight >= world.getMaxHeight()) continue;
                boolean safeArea = true;
                for (int dx = -structureRadius; dx <= structureRadius && safeArea; dx++) {
                    for (int dz = -structureRadius; dz <= structureRadius && safeArea; dz++) {
                        Location column = new Location(world, x + dx, surfaceY, z + dz);
                        if (!plugin.getPlatform().ownsLocation(column)) {
                            safeArea = false;
                            break;
                        }
                        int columnSurface = world.getHighestBlockYAt(x + dx, z + dz);
                        org.bukkit.block.Block columnFloor = world.getBlockAt(x + dx, columnSurface, z + dz);
                        if (columnSurface > surfaceY || columnSurface < surfaceY - 1
                                || !columnFloor.getType().isSolid() || columnFloor.isLiquid()) {
                            safeArea = false;
                            break;
                        }
                        for (int blockY = surfaceY + 1; blockY <= surfaceY + clearHeight; blockY++) {
                            if (!world.getBlockAt(x + dx, blockY, z + dz).isPassable()) {
                                safeArea = false;
                                break;
                            }
                        }
                    }
                }
                if (safeArea) return new Location(world, x, surfaceY, z);
            }
        }
        plugin.getLogger().warning("No safe random treasure location found after " + attempts + " attempts.");
        return null;
    }

    private Location getFixedLocation(World world) {
        return new Location(world,
                plugin.getConfig().getInt(path() + "fixed-location.x", 200),
                plugin.getConfig().getInt(path() + "fixed-location.y", 80),
                plugin.getConfig().getInt(path() + "fixed-location.z", 200));
    }

    private Sound getConfiguredSound(String key, Sound fallback) {
        String name = plugin.getConfig().getString(path() + key, fallback.name());
        try {
            return Sound.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Invalid sound at " + path() + key + ": " + name);
            return fallback;
        }
    }

    private String formatTime(long totalSeconds) {
        if (totalSeconds <= 0) {
            return "00:00";
        }
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? String.format("%02d:%02d:%02d", hours, minutes, seconds)
                : String.format("%02d:%02d", minutes, seconds);
    }

    public void manualReload() {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
        cleanupEvent();
    }

    public void manualCreate(CommandSender sender) {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
        cleanupEvent();
        spawnAttempts = 0;
        plugin.getPlatform().runGlobalLater(this::spawnEvent, 2L);
        plugin.getMessages().send(sender, "treasure-created");
    }

    public void manualRemove(CommandSender sender) {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
        cleanupEvent();
        plugin.getMessages().send(sender, "event-removed");
    }

    public void teleportPlayer(Player player) {
        if (isActive() && eventCenter != null) {
            Location target = eventCenter.clone().add(0, 5, 0);
            plugin.getPlatform().runEntity(player, () -> {
                if (plugin.getPlatform().teleport(player, target)) plugin.getMessages().send(player, "teleported");
            });
        } else {
            plugin.getMessages().send(player, "event-inactive");
        }
    }

    public long getTimeUntilNext() {
        return isActive() ? eventDurationLeft + getConfigRespawnTime() : respawnTimeLeft;
    }

    public boolean isActive() {
        return eventCenter != null && !isFinishing;
    }

    public Location getCenterLocation() {
        return isActive() ? eventCenter : null;
    }

    public String getEventName() {
        return plugin.getConfig().getString(path() + "name", "Treasure Vault");
    }

    public long getRemainingDuration() {
        return eventDurationLeft;
    }

    public long getRespawnTimeLeft() {
        return respawnTimeLeft;
    }

    public long getConfigRespawnTime() {
        return plugin.getConfig().getLong(path() + "respawn-time", 3600L);
    }
}
