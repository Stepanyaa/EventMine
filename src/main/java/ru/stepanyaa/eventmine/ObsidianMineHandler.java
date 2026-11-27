package ru.stepanyaa.eventmine;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import ru.stepanyaa.eventmine.platform.PlatformTask;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class ObsidianMineHandler implements Listener{

    private final EventMinePlugin plugin;
    private final Random random = ThreadLocalRandom.current();
    private final Set<Chunk> eventChunks = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Chunk, Boolean>());
    private final Set<Location> mineBlocks = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Location, Boolean>());
    private final Map<Location, BlockState> originalBlocks = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, Entity> displayEntities = new java.util.concurrent.ConcurrentHashMap<>();

    private volatile Location currentCenter;
    private volatile String currentType = "default";
    private volatile PlatformTask timerTask;
    private volatile long respawnTimeLeft;
    private volatile PlatformTask cleanupTask;
    private volatile long eventTimeLeft;
    private volatile UUID timeDisplayUUID;
    private volatile UUID blocksDisplayUUID;
    private volatile boolean finishing;
    private volatile boolean warnedChanceOverflow;
    private volatile int spawnAttempts;
    private volatile PlatformTask spawnRetryTask;

    public ObsidianMineHandler(EventMinePlugin plugin) {
        this.plugin = plugin;
    }

    public void onDisable() {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) timerTask.cancel();
        if (cleanupTask != null) cleanupTask.cancel();
        regenerateWorld();
        removeEntity(timeDisplayUUID);
        removeEntity(blocksDisplayUUID);
        timeDisplayUUID = null;
        blocksDisplayUUID = null;
    }

    private String path() {
        return "events.obsidian_mine.";
    }

    
    
    

    public void startRespawnTimer() {
        if (isActive() || (timerTask != null && !timerTask.isCancelled())) return;
        respawnTimeLeft = Math.max(0L, plugin.getConfig().getLong(path() + "respawn-time", 3600L));
        long warnSec = plugin.getConfig().getLong(path() + "broadcast-before", 60L);
        timerTask = plugin.getPlatform().runGlobalTimer(() -> {
            if (Bukkit.getOnlinePlayers().isEmpty()) return;
            if (respawnTimeLeft <= 0L) {
                if (timerTask != null) timerTask.cancel();
                timerTask = null;
                spawnMine(null);
                return;
            }
            if (respawnTimeLeft == warnSec) {
                Map<String, String> placeholders = new HashMap<>();
                placeholders.put("event", plugin.getConfig().getString(path() + "name", "Obsidian Mine"));
                placeholders.put("time", formatTime(respawnTimeLeft));
                plugin.getMessages().broadcast("upcoming", placeholders);
            }
            respawnTimeLeft--;
        }, 0L, 20L);
    }

    private void startEventTimer() {
        eventTimeLeft = plugin.getConfig().getLong(path() + "mine-duration", 900L);
        timerTask = plugin.getPlatform().runRegionTimer(currentCenter, () -> {
            eventTimeLeft--;
            String display = plugin.getConfig().getString("display.obsidian-mine.time", "&eTime: &b%time%");
            updateDisplay(timeDisplayUUID, display.replace("%time%", formatTime(eventTimeLeft)));
            if (eventTimeLeft <= 0L) finishEvent("timeout");
        }, 20L, 20L);
    }

    private void spawnMine(String forcedType) {
        if (Bukkit.getWorlds().isEmpty()) {
            plugin.getLogger().severe("Cannot spawn the Obsidian Mine: no worlds are loaded.");
            return;
        }
        World world = Bukkit.getWorld(plugin.getConfig().getString(path() + "world", "world"));
        if (world == null) world = Bukkit.getWorlds().get(0);
        boolean randomSpawn = plugin.getConfig().getBoolean(path() + "random-spawn.enabled", true);
        int spawnRadius = Math.max(1, Math.min(1000000, plugin.getConfig().getInt(path() + "random-spawn.radius", 2000)));
        int x = randomSpawn
                ? plugin.getConfig().getInt(path() + "random-spawn.center-x", 0) + random.nextInt(spawnRadius * 2 + 1) - spawnRadius
                : plugin.getConfig().getInt(path() + "fixed-location.x", 100);
        int z = randomSpawn
                ? plugin.getConfig().getInt(path() + "random-spawn.center-z", 0) + random.nextInt(spawnRadius * 2 + 1) - spawnRadius
                : plugin.getConfig().getInt(path() + "fixed-location.z", 100);
        int anchorY = randomSpawn ? plugin.getConfig().getInt(path() + "random-spawn.min-y", 60) : plugin.getConfig().getInt(path() + "fixed-location.y", 70);
        Location anchor = new Location(world, x + 0.5, anchorY, z + 0.5);
        final World targetWorld = world;
        final boolean useRandom = randomSpawn;
        plugin.getPlatform().runRegion(anchor, () -> spawnMineAt(forcedType, targetWorld, x, z, useRandom));
    }

    private void spawnMineAt(String forcedType, World world, int x, int z, boolean randomSpawn) {
        respawnTimeLeft = 0L;
        regenerateWorld();
        currentType = forcedType != null && plugin.getConfig().contains(path() + "types." + forcedType) ? forcedType : "default";
        currentCenter = randomSpawn ? findRandomLocation(world, x, z) : getFixedLocation(world);
        if (currentCenter == null) {
            int maximumAttempts = Math.max(1, plugin.getConfig().getInt(path() + "random-spawn.max-attempts", 12));
            spawnAttempts++;
            if (randomSpawn && spawnAttempts < maximumAttempts) {
                plugin.getLogger().warning("No safe Obsidian Mine location found. Retrying (" + spawnAttempts + "/" + maximumAttempts + ").");
                if (spawnRetryTask != null) spawnRetryTask.cancel();
                spawnRetryTask = plugin.getPlatform().runGlobalLater(() -> {
                    spawnRetryTask = null;
                    spawnMine(forcedType);
                }, 40L);
            } else {
                spawnAttempts = 0;
                plugin.getLogger().warning("Could not find a safe location for the Obsidian Mine after " + maximumAttempts + " attempts.");
                startRespawnTimer();
            }
            return;
        }
        spawnAttempts = 0;
        int halfW = Math.max(1, plugin.getConfig().getInt(path() + "size.width", 5)) / 2;
        int halfH = Math.max(1, plugin.getConfig().getInt(path() + "size.height", 5)) / 2;
        int halfD = Math.max(1, plugin.getConfig().getInt(path() + "size.depth", 5)) / 2;
        mineBlocks.clear();
        originalBlocks.clear();
        finishing = false;
        warnedChanceOverflow = false;
        for (int dx = -halfW; dx <= halfW; dx++) {
            for (int dy = -halfH; dy <= halfH; dy++) {
                for (int dz = -halfD; dz <= halfD; dz++) {
                    final Location loc = currentCenter.clone().add(dx, dy, dz);
                    final Location blockLoc = new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
                    Runnable placement = () -> {
                        forceChunk(blockLoc);
                        originalBlocks.put(blockLoc.clone(), loc.getBlock().getState());
                        double rand = random.nextDouble() * 100.0;
                        Material newMat = Material.OBSIDIAN;
                        ConfigurationSection mats = plugin.getConfig().getConfigurationSection(path() + "materials");
                        if (mats != null) {
                            double cumulative = 0.0;
                            for (String key : mats.getKeys(false)) {
                                cumulative += Math.max(0.0, mats.getDouble(key));
                                if (rand < cumulative) {
                                    Material configured = Material.matchMaterial(key);
                                    if (configured != null && configured.isBlock()) newMat = configured;
                                    break;
                                }
                            }
                        }
                        loc.getBlock().setType(newMat, false);
                        mineBlocks.add(blockLoc.clone());
                    };
                    if (plugin.getPlatform().isFolia()) plugin.getPlatform().runRegion(blockLoc, placement);
                    else placement.run();
                }
            }
        }
        String name = "default".equals(currentType)
                ? plugin.getConfig().getString(path() + "name", "Obsidian Mine")
                : plugin.getConfig().getString(path() + "types." + currentType + ".name", "Obsidian Mine");
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("event", name);
        placeholders.put("x", String.valueOf(currentCenter.getBlockX()));
        placeholders.put("y", String.valueOf(currentCenter.getBlockY()));
        placeholders.put("z", String.valueOf(currentCenter.getBlockZ()));
        plugin.getMessages().broadcast("spawned", placeholders);
        Sound spawnSound = getConfiguredSound("sounds.spawn", Sound.BLOCK_END_PORTAL_SPAWN);
        float volume = (float) plugin.getConfig().getDouble(path() + "sounds.volume", 0.8);
        float pitch = (float) plugin.getConfig().getDouble(path() + "sounds.pitch", 1.0);
        plugin.getPlatform().executeGlobal(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.getPlatform().runEntity(player, () -> player.playSound(player.getLocation(), spawnSound, volume, pitch));
            }
        });
        int displayHeightOffset = halfH + 4;
        Location displayLoc = currentCenter.clone().add(0, displayHeightOffset, 0);
        eventTimeLeft = Math.max(1L, plugin.getConfig().getLong(path() + "mine-duration", 900L));
        String timerText = plugin.getConfig().getString("display.obsidian-mine.time", "&eTime: &b%time%");
        String blocksText = plugin.getConfig().getString("display.obsidian-mine.remaining-blocks", "&eBlocks left: &b%amount%");
        timeDisplayUUID = spawnDisplay(displayLoc.clone().add(0, 1, 0), timerText.replace("%time%", formatTime(eventTimeLeft)));
        blocksDisplayUUID = spawnDisplay(displayLoc, blocksText.replace("%amount%", String.valueOf(mineBlocks.size())));
        startEventTimer();
    }

    private void forceChunk(Location location) {
        Chunk chunk = location.getChunk();
        if (eventChunks.add(chunk)) {
            plugin.getPlatform().setChunkForceLoaded(chunk, true);
        }
    }

    private void regenerateWorld() {
        for (BlockState state : originalBlocks.values()) {
            Location stateLocation = state.getLocation();
            plugin.getPlatform().runRegion(stateLocation, () -> state.update(true, false));
        }
        finishing = false;
        mineBlocks.clear();
        originalBlocks.clear();
        currentCenter = null;
        currentType = "default";
        for (Chunk chunk : eventChunks) {
            plugin.getPlatform().setChunkForceLoaded(chunk, false);
        }
        eventChunks.clear();
        removeEntity(timeDisplayUUID);
        removeEntity(blocksDisplayUUID);
        timeDisplayUUID = null;
        blocksDisplayUUID = null;
    }

    private void finishEvent(String reason) {
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
        finishing = true;
        String key = reason.equals("timeout") ? "timeout" : "mined-out";
        plugin.getMessages().broadcast(key);
        plugin.getMessages().broadcast("cleanup-start");
        removeEntity(timeDisplayUUID);
        removeEntity(blocksDisplayUUID);
        timeDisplayUUID = null;
        blocksDisplayUUID = null;
        plugin.getTreasureHandler().startRespawnTimer();
        Location cleanupLocation = currentCenter == null ? getFixedLocation(Bukkit.getWorlds().get(0)) : currentCenter.clone();
        cleanupTask = plugin.getPlatform().runRegionLater(cleanupLocation, () -> {
            regenerateWorld();
            cleanupTask = null;
        }, 1200L);
    }

    
    
    

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent e) {
        if (currentCenter == null) return;
        if (plugin.hasAdminPermission(e.getPlayer())) return;

        if (e.getBlock().getLocation().distanceSquared(currentCenter) <= Math.pow(plugin.getConfig().getDouble(path() + "protection.radius", 15), 2)) {
            if (plugin.getConfig().getStringList(path() + "protection.blocked-blocks")
                    .contains(e.getBlock().getType().name())) {
                e.setCancelled(true);
                plugin.getMessages().send(e.getPlayer(), "block-place-denied");
            }
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent e) {
        if (e.isCancelled() || finishing) return;

        Location brokenLoc = e.getBlock().getLocation();

        if (!mineBlocks.contains(brokenLoc)) return;
        if (!isEventMaterial(e.getBlock().getType())) return;

        Player p = e.getPlayer();
        e.setDropItems(false);
        e.setExpToDrop(0);

        String dropPath = path() + "types." + currentType + ".drops.";
        ConfigurationSection drops = plugin.getConfig().getConfigurationSection(dropPath);

        if (drops != null) {
            giveMoney(p, dropPath);
        }

        String selectedBonus = null;
        if (drops != null) {
            Map<String, Double> bonusWeights = new LinkedHashMap<>();
            addCategoryWeight(bonusWeights, drops, "common-resources");
            addCategoryWeight(bonusWeights, drops, "rare-resources");
            addCategoryWeight(bonusWeights, drops, "legendary");
            addCategoryWeight(bonusWeights, drops, "points");
            addCategoryWeight(bonusWeights, drops, "effects");
            addCategoryWeight(bonusWeights, drops, "event-items");

            if (!bonusWeights.isEmpty()) {
                double totalChance = bonusWeights.values().stream()
                        .mapToDouble(value -> Math.max(0.0, value))
                        .sum();
                if (totalChance > 100.0 && !warnedChanceOverflow) {
                    warnedChanceOverflow = true;
                    plugin.getLogger().warning("The sum of Obsidian Mine reward chances exceeds 100%. "
                            + "Extra chance values will not be reachable.");
                }
                double roll = random.nextDouble() * 100.0;
                double cumulative = 0.0;
                for (Map.Entry<String, Double> entry : bonusWeights.entrySet()) {
                    cumulative += Math.max(0.0, entry.getValue());
                    if (roll < cumulative) {
                        selectedBonus = entry.getKey();
                        break;
                    }
                }
            }
        }

        if (selectedBonus != null) {
            switch (selectedBonus) {
                case "points":
                    givePoints(p, dropPath);
                    break;
                case "effects":
                    giveEffect(p, dropPath);
                    break;
                case "event-items":
                    giveSpecialItem(p, dropPath);
                    break;
                case "common-resources":
                case "rare-resources":
                case "legendary":
                    giveRandomItems(p, dropPath + selectedBonus);
                    break;
            }
        }

        for (ItemStack extraReward : plugin.getRewardManager("obsidian").rollLoot()) {
            Map<Integer, ItemStack> leftovers = p.getInventory().addItem(extraReward);
            for (ItemStack leftover : leftovers.values()) p.getWorld().dropItemNaturally(p.getLocation(), leftover);
        }

        p.playSound(p.getLocation(), getConfiguredSound("sounds.block-break", Sound.ENTITY_EXPERIENCE_ORB_PICKUP),
                (float) plugin.getConfig().getDouble(path() + "sounds.volume", 0.8),
                (float) plugin.getConfig().getDouble(path() + "sounds.pitch", 1.4));

        mineBlocks.remove(brokenLoc);

        String blocksText = plugin.getConfig().getString("display.obsidian-mine.remaining-blocks", "&eBlocks left: &b%amount%");
        updateDisplay(blocksDisplayUUID, blocksText.replace("%amount%", String.valueOf(mineBlocks.size())));

        if (mineBlocks.isEmpty()) {
            finishEvent("depleted");
        }
    }
    private void addCategoryWeight(Map<String, Double> map, ConfigurationSection parent, String child) {
        ConfigurationSection sec = parent.getConfigurationSection(child);
        if (sec != null) {
            double chance = sec.getDouble("chance", 0.0);
            if (chance > 0.0) {
                map.put(child, chance);
            }
        }
    }
    private boolean isEventMaterial(Material material) {
        ConfigurationSection section = plugin.getConfig().getConfigurationSection(path() + "materials");
        return section != null && section.getKeys(false).contains(material.name());
    }

    
    
    

    private void giveMoney(Player p, String base) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(base + "money");
        if (sec != null) {
            double chance = Math.max(0.0, Math.min(100.0, sec.getDouble("chance", 100.0)));
            int amt = Math.max(0, sec.getInt("amount", 10));
            if (amt > 0 && random.nextDouble() * 100.0 < chance) {

                if (plugin.getEconomyManager().giveMoney(p, amt)) {
                    plugin.getMessages().send(p, "money-reward", Collections.singletonMap("amount", String.valueOf(amt)));
                } else if (plugin.getEconomyManager().hasVault()) {
                    plugin.getLogger().warning("Vault economy rejected the money reward for " + p.getName() + ".");
                }
            }
        }
    }

    private void giveRandomItems(Player p, String path) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(path);
        if (sec == null) return;
        List<String> items = sec.getStringList("items");
        if (items.isEmpty()) return;

        String chosen = items.get(random.nextInt(items.size()));
        Material mat = Material.matchMaterial(chosen);
        if (mat == null || !mat.isItem()) {
            plugin.getLogger().warning("Invalid Obsidian Mine reward material: " + chosen);
            return;
        }
        int min = Math.max(1, sec.getInt("min-amount", 1));
        int max = Math.max(min, sec.getInt("max-amount", min));
        int amount = min + random.nextInt(max - min + 1);
        Map<Integer, ItemStack> leftovers = p.getInventory().addItem(new ItemStack(mat, amount));
        for (ItemStack leftover : leftovers.values()) p.getWorld().dropItemNaturally(p.getLocation(), leftover);
    }

    private void givePoints(Player p, String base) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(base + "points");
        if (sec == null) return;
        int min = Math.max(1, sec.getInt("min", 1));
        int max = Math.max(min, sec.getInt("max", 2));
        int amt = min + random.nextInt(max - min + 1);

        if (plugin.getEconomyManager().givePoints(p, amt)) {
            plugin.getMessages().send(p, "points-reward", Collections.singletonMap("amount", String.valueOf(amt)));
        } else if (plugin.getEconomyManager().hasPlayerPoints()) {
            plugin.getLogger().warning("PlayerPoints rejected the points reward for " + p.getName() + ".");
        }
    }

    private void giveEffect(Player p, String base) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(base + "effects");
        if (sec == null) return;
        List<String> list = sec.getStringList("list");
        if (list.isEmpty()) return;

        String[] data = list.get(random.nextInt(list.size())).split(":");
        if (data.length != 3) return;

        PotionEffectType type = PotionEffectType.getByName(data[0]);
        if (type == null) return;

        try {
            int duration = Math.max(1, Integer.parseInt(data[1]));
            int amplifier = Math.max(0, Integer.parseInt(data[2]) - 1);
            p.addPotionEffect(new PotionEffect(type, duration, amplifier));
            plugin.getMessages().send(p, "effect-reward", Collections.singletonMap("effect", type.getName()));
        } catch (NumberFormatException exception) {
            plugin.getLogger().warning("Invalid effect reward entry: " + String.join(":", data));
        }
    }

    private void giveSpecialItem(Player p, String base) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(base + "event-items");
        if (sec == null) return;

        for (String key : sec.getKeys(false)) {
            ConfigurationSection item = sec.getConfigurationSection(key);
            if (item == null) continue;
            if (random.nextDouble() * 100 < item.getDouble("chance", 0)) {
                String cmd = item.getString("command", "")
                        .replace("%player%", p.getName());
                if (!cmd.trim().isEmpty()) {
                    plugin.getPlatform().executeGlobal(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd));
                }

                if (item.getBoolean("broadcast", false)) {
                    String msg = item.getString("broadcast-message", "")
                            .replace("%player%", p.getName());
                    plugin.getPlatform().executeGlobal(() -> Bukkit.broadcastMessage(plugin.getMessages().colorize(msg)));
                }
                return;
            }
        }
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
        int radius = Math.max(1, Math.min(1000000, plugin.getConfig().getInt(path() + "random-spawn.radius", 2000)));
        int minY = plugin.getConfig().getInt(path() + "random-spawn.min-y", 60);
        int maxY = plugin.getConfig().getInt(path() + "random-spawn.max-y", 90);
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
                int halfWidth = Math.max(1, plugin.getConfig().getInt(path() + "size.width", 5)) / 2;
                int halfHeight = Math.max(1, plugin.getConfig().getInt(path() + "size.height", 5)) / 2;
                int halfDepth = Math.max(1, plugin.getConfig().getInt(path() + "size.depth", 5)) / 2;
                int y = surfaceY + 1 + halfHeight;
                int topY = surfaceY + 1 + halfHeight * 2;
                if (y < minY || y > maxY || topY >= world.getMaxHeight()) continue;
                boolean safeArea = true;
                for (int dx = -halfWidth; dx <= halfWidth && safeArea; dx++) {
                    for (int dz = -halfDepth; dz <= halfDepth && safeArea; dz++) {
                        Location column = new Location(world, x + dx, surfaceY + 1, z + dz);
                        if (!plugin.getPlatform().ownsLocation(column)) {
                            safeArea = false;
                            break;
                        }
                        int columnSurface = world.getHighestBlockYAt(x + dx, z + dz);
                        Block columnFloor = world.getBlockAt(x + dx, columnSurface, z + dz);
                        if (columnSurface > surfaceY || columnSurface < surfaceY - 1
                                || !columnFloor.getType().isSolid() || columnFloor.isLiquid()) {
                            safeArea = false;
                            break;
                        }
                        for (int blockY = surfaceY + 1; blockY <= topY; blockY++) {
                            if (!world.getBlockAt(x + dx, blockY, z + dz).isPassable()) {
                                safeArea = false;
                                break;
                            }
                        }
                    }
                }
                if (safeArea) return new Location(world, x + 0.5, y, z + 0.5);
            }
        }
        plugin.getLogger().warning("No safe random mine location found after " + attempts + " attempts.");
        return null;
    }

    private Location getFixedLocation(World world) {
        int x = plugin.getConfig().getInt(path() + "fixed-location.x", 100);
        int y = plugin.getConfig().getInt(path() + "fixed-location.y", 70);
        int z = plugin.getConfig().getInt(path() + "fixed-location.z", 100);
        return new Location(world, x + 0.5, y, z + 0.5);
    }

    private String formatTime(long totalSeconds) {
        if (totalSeconds <= 0) {
            return "00:00";
        }

        long hours   = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;

        if (hours > 0) {
            return String.format("%02d:%02d:%02d", hours, minutes, seconds);
        } else {
            return String.format("%02d:%02d", minutes, seconds);
        }
    }
    public JavaPlugin getPlugin() {
        return plugin;
    }
    public void manualReload() {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) timerTask.cancel();
        if (cleanupTask != null) cleanupTask.cancel();
        regenerateWorld();
    }
    public boolean isActive() {
        return currentCenter != null && !finishing;
    }

    public String getEventName() {
        return getPlugin().getConfig().getString(path() + "name", "Неизвестный ивент");
    }

    public Location getCenterLocation() {
        return isActive() ? currentCenter : null;
    }

    public void manualCreate(CommandSender sender) {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) timerTask.cancel();
        if (cleanupTask != null) cleanupTask.cancel();
        spawnAttempts = 0;
        regenerateWorld();
        plugin.getPlatform().runGlobalLater(() -> spawnMine(null), 2L);
        plugin.getMessages().send(sender, "obsidian-created");
    }

    public void manualRemove(CommandSender sender) {
        if (spawnRetryTask != null) spawnRetryTask.cancel();
        spawnRetryTask = null;
        if (timerTask != null) timerTask.cancel();
        if (cleanupTask != null) cleanupTask.cancel();
        regenerateWorld();
        plugin.getMessages().send(sender, "event-removed");
    }

    public void teleportPlayer(Player player) {
        if (isActive() && getCenterLocation() != null) {
            Location target = getCenterLocation().clone().add(0, 5, 0);
            plugin.getPlatform().runEntity(player, () -> {
                if (plugin.getPlatform().teleport(player, target)) plugin.getMessages().send(player, "teleported");
            });
        } else {
            plugin.getMessages().send(player, "event-inactive");
        }
    }

    public long getTimeUntilNext() {
        long respawn = plugin.getConfig().getLong(path() + "respawn-time", 3600L);
        if (isActive()) {
            return eventTimeLeft + respawn;
        }
        return respawnTimeLeft;
    }
    public long getRemainingDuration() {
        return eventTimeLeft;
    }

    public long getRespawnTimeLeft() {
        return respawnTimeLeft;
    }

    public long getConfigRespawnTime() {
        return plugin.getConfig().getLong(path() + "respawn-time", 5400L);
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
}