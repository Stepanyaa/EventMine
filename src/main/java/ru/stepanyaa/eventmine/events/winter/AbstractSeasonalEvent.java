package ru.stepanyaa.eventmine.events.winter;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.ChatColor;
import org.bukkit.Particle;
import org.bukkit.Color;
import org.bukkit.block.data.BlockData;
import org.bukkit.material.MaterialData;
import ru.stepanyaa.eventmine.EventMinePlugin;
import ru.stepanyaa.eventmine.SpawnLocationValidator;
import ru.stepanyaa.eventmine.eventapi.EventMineEvent;
import ru.stepanyaa.eventmine.platform.PlatformTask;
import ru.stepanyaa.eventmine.season.Season;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public abstract class AbstractSeasonalEvent implements Listener, EventMineEvent {
    protected final EventMinePlugin plugin;
    protected final String id;
    protected final String configPath;
    protected final Random random = ThreadLocalRandom.current();
    protected final Map<Location, BlockState> originalBlocks = new ConcurrentHashMap<>();
    protected final Set<Location> eventBlocks = Collections.newSetFromMap(new ConcurrentHashMap<Location, Boolean>());
    protected final Map<UUID, Entity> spawnedMobs = new ConcurrentHashMap<>();
    protected volatile Location center;
    protected volatile boolean active;
    protected volatile boolean finishing;
    protected volatile boolean spawning;
    protected volatile long timeLeft;
    protected volatile PlatformTask timerTask;
    protected volatile PlatformTask cleanupTask;
    protected volatile PlatformTask retryTask;
    protected volatile PlatformTask spawnTask;
    protected volatile BossBar bossBar;
    protected volatile int attempts;

    protected AbstractSeasonalEvent(EventMinePlugin plugin, String id, String configPath) {
        this.plugin = plugin;
        this.id = id;
        this.configPath = configPath;
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public String getDisplayName() {
        return plugin.getConfig().getString(configPath + ".name", id);
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public boolean isBusy() {
        return spawning || center != null || active || finishing
                || (retryTask != null && !retryTask.isCancelled())
                || (cleanupTask != null && !cleanupTask.isCancelled());
    }

    @Override
    public boolean isEnabled() {
        return plugin.getConfig().getBoolean(configPath + ".enabled", true);
    }

    @Override
    public void startAutomatically() {
        plugin.getPlatform().executeGlobal(() -> spawn(false));
    }

    public void manualCreate(CommandSender sender) {
        if (isBusy()) {
            plugin.getMessages().send(sender, "seasonal-event-already-active");
            return;
        }
        spawn(true);
        plugin.getMessages().send(sender, id.equals("frozen_mine") ? "frozen-mine-created" : "ice-vault-created");
    }

    public void manualRemove(CommandSender sender) {
        if (!isBusy()) {
            plugin.getMessages().send(sender, "event-inactive");
            return;
        }
        if (center == null) {
            if (retryTask != null) retryTask.cancel();
            if (spawnTask != null) spawnTask.cancel();
            retryTask = null;
            spawnTask = null;
            spawning = false;
            attempts = 0;
            plugin.getMessages().send(sender, "event-removed");
            return;
        }
        finish(false, null, true);
        plugin.getMessages().send(sender, "event-removed");
    }

    public void teleportPlayer(Player player) {
        Location location = center;
        if (location == null) {
            plugin.getMessages().send(player, "event-inactive");
            return;
        }
        Location target = location.clone().add(0.5, 2.0, 0.5);
        plugin.getPlatform().runEntity(player, () -> {
            if (plugin.getPlatform().teleport(player, target)) plugin.getMessages().send(player, "teleported");
        });
    }

    public long getRemainingTime() {
        return Math.max(0L, timeLeft);
    }

    public Location getCenterLocation() {
        Location location = center;
        return location == null ? null : location.clone();
    }

    public void onDisable() {
        if (retryTask != null) retryTask.cancel();
        if (spawnTask != null) spawnTask.cancel();
        if (timerTask != null) timerTask.cancel();
        if (cleanupTask != null) cleanupTask.cancel();
        retryTask = null;
        spawnTask = null;
        timerTask = null;
        cleanupTask = null;
        restoreWorld();
        removeBossBar();
        removeMobs();
        active = false;
        finishing = false;
        spawning = false;
        center = null;
    }

    protected void spawn(boolean manual) {
        if (isBusy()) return;
        spawning = true;
        spawnAttempt(manual);
    }

    private void spawnAttempt(boolean manual) {
        if (Bukkit.getWorlds().isEmpty()) {
            spawning = false;
            plugin.getLogger().warning("Cannot spawn seasonal event " + id + ": no loaded worlds.");
            return;
        }
        String worldName = plugin.getConfig().getString(configPath + ".world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null) world = Bukkit.getWorlds().get(0);
        boolean randomSpawn = plugin.getConfig().getBoolean(configPath + ".random-spawn.enabled", true);
        int x;
        int z;
        if (randomSpawn) {
            int radius = Math.max(1, Math.min(1000000, plugin.getConfig().getInt(configPath + ".random-spawn.radius", 2000)));
            x = plugin.getConfig().getInt(configPath + ".random-spawn.center-x", 0) + random.nextInt(radius * 2 + 1) - radius;
            z = plugin.getConfig().getInt(configPath + ".random-spawn.center-z", 0) + random.nextInt(radius * 2 + 1) - radius;
        } else {
            x = plugin.getConfig().getInt(configPath + ".fixed-location.x", 0);
            z = plugin.getConfig().getInt(configPath + ".fixed-location.z", 0);
        }
        Location anchor = new Location(world, x + 0.5, world.getSpawnLocation().getBlockY(), z + 0.5);
        final World targetWorld = world;
        final int targetX = x;
        final int targetZ = z;
        try {
            PlatformTask scheduled = plugin.getPlatform().runRegion(anchor,
                    () -> trySpawn(targetWorld, targetX, targetZ, randomSpawn, manual));
            if (spawning && center == null && retryTask == null) spawnTask = scheduled;
        } catch (RuntimeException exception) {
            spawning = false;
            plugin.getLogger().warning("Could not schedule seasonal event " + id + " spawn: " + exception.getMessage());
        }
    }

    private void trySpawn(World world, int x, int z, boolean randomSpawn, boolean manual) {
        spawnTask = null;
        if (!spawning) return;
        int radiusX;
        int radiusZ;
        int clearHeight;
        if ("frozen_mine".equals(id)) {
            radiusX = Math.max(3, plugin.getConfig().getInt(configPath + ".size.width", 9)) / 2;
            radiusZ = Math.max(3, plugin.getConfig().getInt(configPath + ".size.depth", 9)) / 2;
            clearHeight = Math.max(2, plugin.getConfig().getInt(configPath + ".size.height", 4)) + 2;
        } else {
            radiusX = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.radius", 4));
            radiusZ = radiusX;
            clearHeight = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.wall-height", 4)) + 3;
        }
        int naturalGroundY = randomSpawn
                ? SpawnLocationValidator.getAreaGroundY(plugin, world, x, z, radiusX, radiusZ)
                : SpawnLocationValidator.getGroundY(world, x, z);
        int surfaceY = randomSpawn ? naturalGroundY
                : plugin.getConfig().getInt(configPath + ".fixed-location.y", naturalGroundY);
        if (!SpawnLocationValidator.isSafeArea(plugin, world, x, surfaceY, z, radiusX, radiusZ, clearHeight)) {
            retrySpawn(world, randomSpawn, manual);
            return;
        }
        center = new Location(world, x + 0.5, surfaceY + 1.0, z + 0.5);
        spawning = false;
        active = true;
        finishing = false;
        timeLeft = Math.max(30L, plugin.getConfig().getLong(configPath + ".duration", 900L));
        originalBlocks.clear();
        eventBlocks.clear();
        spawnedMobs.clear();
        buildStructure(center.clone());
        spawnMobs();
        createBossBar();
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("event", getDisplayName());
        placeholders.put("x", String.valueOf(center.getBlockX()));
        placeholders.put("y", String.valueOf(center.getBlockY()));
        placeholders.put("z", String.valueOf(center.getBlockZ()));
        String notificationSound = plugin.getConfig().getString(configPath + ".sounds.spawn-sound", "BLOCK_GLASS_BREAK");
        float notificationVolume = (float) plugin.getConfig().getDouble(configPath + ".sounds.spawn-volume", 1.0);
        float notificationPitch = (float) plugin.getConfig().getDouble(configPath + ".sounds.spawn-pitch", 0.9);
        plugin.getMessages().broadcastEvent("seasonal-event-spawned", placeholders,
                notificationSound, notificationVolume, notificationPitch);
        spawnSeasonParticles(center);
        attempts = 0;
        timerTask = plugin.getPlatform().runRegionTimer(center, () -> {
            if (!active || finishing) return;
            timeLeft--;
            updateBossBar();
            if (timeLeft % 10L == 0L) spawnSeasonParticles(center);
            if (timeLeft <= 0L) onTimeExpired();
        }, 20L, 20L);
    }

    private void retrySpawn(World world, boolean randomSpawn, boolean manual) {
        int maxAttempts = Math.max(200, plugin.getConfig().getInt(configPath + ".random-spawn.max-attempts", 200));
        attempts++;
        if (!randomSpawn || attempts >= maxAttempts) {
            attempts = 0;
            spawning = false;
            plugin.getLogger().warning("Could not find a safe spawn location for " + id + " after " + maxAttempts + " attempt(s).");
            return;
        }
        if (retryTask != null) retryTask.cancel();
        retryTask = plugin.getPlatform().runGlobalLater(() -> {
            retryTask = null;
            spawnAttempt(manual);
        }, Math.max(1L, plugin.getConfig().getLong(configPath + ".random-spawn.retry-delay-ticks", 5L)));
    }

    protected abstract void buildStructure(Location origin);

    protected abstract void onTimeExpired();

    protected abstract void onFinished(boolean success, Player player);

    protected abstract String getBossBarTitle();

    protected void placeEventBlock(Location location, Material material) {
        Location key = blockKey(location);
        plugin.getPlatform().runRegion(key, () -> {
            if (center == null) return;
            Block block = key.getBlock();
            originalBlocks.put(key.clone(), block.getState());
            block.setType(material, false);
            eventBlocks.add(key.clone());
        });
    }

    protected void spawnMobs() {
        int amount = Math.max(0, plugin.getConfig().getInt(configPath + ".mobs.amount", 5));
        List<String> configured = plugin.getConfig().getStringList(configPath + ".mobs.types");
        if (configured.isEmpty()) configured = defaultMobTypes();
        for (int i = 0; i < amount; i++) {
            String typeName = configured.get(random.nextInt(configured.size()));
            EntityType type;
            try {
                type = EntityType.valueOf(typeName.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Unknown mob type in " + configPath + ".mobs.types: " + typeName);
                continue;
            }
            int radius = Math.max(5, plugin.getConfig().getInt(configPath + ".mobs.spawn-radius", 7));
            int dx = random.nextBoolean() ? radius : -radius;
            int dz = random.nextInt(radius * 2 + 1) - radius;
            Location spawn = center.clone().add(dx, 0, dz);
            plugin.getPlatform().runRegion(spawn, () -> {
                if (center == null || !spawn.getBlock().isPassable() || !spawn.clone().add(0, 1, 0).getBlock().isPassable()) return;
                Entity entity = spawn.getWorld().spawnEntity(spawn, type);
                if (entity instanceof LivingEntity) {
                    LivingEntity living = (LivingEntity) entity;
                    living.setRemoveWhenFarAway(true);
                    strengthenMob(living, type);
                }
                spawnedMobs.put(entity.getUniqueId(), entity);
            });
        }
    }

    protected void strengthenMob(LivingEntity entity, EntityType type) {
        String path = configPath + ".mobs.";
        applyAttributeMultiplier(entity, Attribute.GENERIC_MAX_HEALTH,
                Math.max(1.0, plugin.getConfig().getDouble(path + "health-multiplier", 1.0)), true);
        applyAttributeMultiplier(entity, Attribute.GENERIC_ATTACK_DAMAGE,
                Math.max(1.0, plugin.getConfig().getDouble(path + "damage-multiplier", 1.0)), false);
        applyAttributeMultiplier(entity, Attribute.GENERIC_MOVEMENT_SPEED,
                Math.max(1.0, plugin.getConfig().getDouble(path + "speed-multiplier", 1.0)), false);

        if (!plugin.getConfig().getBoolean(path + "equipment.enabled", true)) return;
        org.bukkit.inventory.EntityEquipment equipment = entity.getEquipment();
        if (equipment == null) return;
        if (type == EntityType.STRAY || type == EntityType.SKELETON) {
            equipment.setHelmet(new ItemStack(Material.IRON_HELMET));
            equipment.setHelmetDropChance(0.0f);
        } else if (type == EntityType.ZOMBIE || type == EntityType.HUSK) {
            equipment.setItemInMainHand(new ItemStack(Material.IRON_SWORD));
            equipment.setHelmet(new ItemStack(Material.IRON_HELMET));
            equipment.setChestplate(new ItemStack(Material.IRON_CHESTPLATE));
            equipment.setItemInMainHandDropChance(0.0f);
            equipment.setHelmetDropChance(0.0f);
            equipment.setChestplateDropChance(0.0f);
        }
    }

    private void applyAttributeMultiplier(LivingEntity entity, Attribute attribute, double multiplier, boolean heal) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null || multiplier == 1.0) return;
        double value = Math.min(2048.0, instance.getBaseValue() * multiplier);
        instance.setBaseValue(value);
        if (heal) entity.setHealth(Math.min(value, entity.getMaxHealth()));
    }

    protected List<String> defaultMobTypes() {
        List<String> defaults = new ArrayList<>();
        defaults.add("STRAY");
        defaults.add("ZOMBIE");
        defaults.add("SKELETON");
        return defaults;
    }

    protected void finish(boolean success, Player player, boolean immediateCleanup) {
        if (finishing || center == null) return;
        finishing = true;
        active = false;
        spawning = false;
        if (retryTask != null) retryTask.cancel();
        if (spawnTask != null) spawnTask.cancel();
        retryTask = null;
        spawnTask = null;
        if (timerTask != null) timerTask.cancel();
        timerTask = null;
        onFinished(success, player);
        removeBossBar();
        Location cleanupLocation = center.clone();
        long delay = immediateCleanup ? 0L : Math.max(0L, plugin.getConfig().getLong(configPath + ".cleanup-delay-seconds", 60L)) * 20L;
        cleanupTask = plugin.getPlatform().runRegionLater(cleanupLocation, () -> {
            restoreWorld();
            removeMobs();
            eventBlocks.clear();
            originalBlocks.clear();
            center = null;
            finishing = false;
            cleanupTask = null;
        }, delay);
    }

    protected void restoreWorld() {
        for (Map.Entry<Location, BlockState> entry : new HashMap<>(originalBlocks).entrySet()) {
            Location location = entry.getKey();
            BlockState state = entry.getValue();
            plugin.getPlatform().runRegion(location, () -> state.update(true, false));
        }
        originalBlocks.clear();
        eventBlocks.clear();
    }

    protected void removeMobs() {
        for (Entity entity : new ArrayList<>(spawnedMobs.values())) {
            if (entity == null) continue;
            plugin.getPlatform().runEntity(entity, () -> {
                if (entity.isValid()) entity.remove();
            });
        }
        spawnedMobs.clear();
    }

    protected void createBossBar() {
        if (!plugin.getConfig().getBoolean(configPath + ".bossbar.enabled", true)) return;
        BarColor color = BarColor.BLUE;
        BarStyle style = BarStyle.SOLID;
        try {
            String configured = plugin.getSeasonManager().getVisual("bossbar-color", "BLUE");
            color = BarColor.valueOf(configured.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
        }
        try {
            String configured = plugin.getSeasonManager().getVisual("bossbar-style", "SOLID");
            style = BarStyle.valueOf(configured.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
        }
        final BarColor selectedColor = color;
        final BarStyle selectedStyle = style;
        plugin.getPlatform().executeGlobal(() -> {
            if (!active || center == null) return;
            BossBar bar = Bukkit.createBossBar(getBossBarTitle(), selectedColor, selectedStyle);
            bar.setProgress(1.0);
            bar.setVisible(true);
            bossBar = bar;
            syncBossBarPlayers(bar);
        });
    }

    protected void updateBossBar() {
        BossBar bar = bossBar;
        if (bar == null) return;
        final double progress = Math.max(0.0, Math.min(1.0, (double) timeLeft / Math.max(1L,
                plugin.getConfig().getLong(configPath + ".duration", 900L))));
        final String title = getBossBarTitle();
        plugin.getPlatform().executeGlobal(() -> {
            if (bossBar != bar) return;
            bar.setProgress(progress);
            bar.setTitle(title);
            syncBossBarPlayers(bar);
        });
    }

    private void syncBossBarPlayers(BossBar bar) {
        if (bar == null) return;
        for (Player player : Bukkit.getOnlinePlayers()) syncBossBarPlayer(bar, player);
    }

    private void syncBossBarPlayer(BossBar bar, Player player) {
        syncBossBarPlayer(bar, player, null);
    }

    private void syncBossBarPlayer(BossBar bar, Player player, Location expectedLocation) {
        if (bar == null || player == null) return;
        final Location targetLocation = expectedLocation == null ? null : expectedLocation.clone();
        plugin.getPlatform().runEntity(player, () -> {
            if (bossBar != bar) return;
            Location eventCenter = center;
            Location playerLocation = plugin.getPlatform().isFolia() || targetLocation == null
                    ? player.getLocation() : targetLocation;
            double radius = Math.max(1.0, plugin.getConfig().getDouble(configPath + ".bossbar.radius", 80.0));
            boolean inRange = active && !finishing && eventCenter != null && playerLocation != null
                    && playerLocation.getWorld() != null
                    && playerLocation.getWorld().equals(eventCenter.getWorld())
                    && playerLocation.distanceSquared(eventCenter) <= radius * radius;
            boolean currentlyVisible = bar.getPlayers().contains(player);
            if (inRange && !currentlyVisible) bar.addPlayer(player);
            else if (!inRange && currentlyVisible) bar.removePlayer(player);
        });
    }

    protected void removeBossBar() {
        BossBar bar = bossBar;
        bossBar = null;
        if (bar != null) plugin.getPlatform().executeGlobal(() -> {
            bar.removeAll();
            bar.setVisible(false);
        });
    }

    @EventHandler
    public void onBossBarPlayerMove(PlayerMoveEvent event) {
        BossBar bar = bossBar;
        if (bar == null || event.getTo() == null) return;
        if (event.getFrom().getWorld().equals(event.getTo().getWorld())
                && event.getFrom().distanceSquared(event.getTo()) < 0.01) return;
        syncBossBarPlayer(bar, event.getPlayer(), event.getTo());
    }

    @EventHandler
    public void onBossBarPlayerJoin(PlayerJoinEvent event) {
        BossBar bar = bossBar;
        if (bar != null) syncBossBarPlayer(bar, event.getPlayer());
    }

    @EventHandler
    public void onBossBarPlayerWorldChange(PlayerChangedWorldEvent event) {
        BossBar bar = bossBar;
        if (bar != null) syncBossBarPlayer(bar, event.getPlayer());
    }

    @EventHandler
    public void onBossBarPlayerQuit(PlayerQuitEvent event) {
        BossBar bar = bossBar;
        if (bar != null) plugin.getPlatform().executeGlobal(() -> {
            if (bossBar == bar) bar.removePlayer(event.getPlayer());
        });
    }

    protected void spawnSeasonParticles(Location location) {
        if (location == null || location.getWorld() == null) return;
        String particleName = plugin.getSeasonManager().getVisual("ambient-particle", "SNOWFLAKE");
        Location particleLocation = location.clone().add(0, 2, 0);
        if (!spawnTypedParticle(particleName, particleLocation, 12, 2.5, 1.0, 2.5, 0.01)) {
            String snowAlternative = "SNOWFLAKE".equalsIgnoreCase(particleName) ? "SNOW_SHOVEL"
                    : "SNOW_SHOVEL".equalsIgnoreCase(particleName) ? "SNOWFLAKE" : null;
            if (snowAlternative == null || !spawnTypedParticle(snowAlternative, particleLocation,
                    12, 2.5, 1.0, 2.5, 0.01)) {
                location.getWorld().spawnParticle(Particle.CLOUD, particleLocation, 8, 2.0, 0.5, 2.0, 0.01);
            }
        }
    }

    private boolean spawnTypedParticle(String particleName, Location location, int count,
                                       double offsetX, double offsetY, double offsetZ, double speed) {
        if (particleName == null || particleName.trim().isEmpty()) return false;
        final Particle particle;
        try {
            particle = Particle.valueOf(particleName.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            return false;
        }
        try {
            Class<?> dataType = particle.getDataType();
            if (dataType == null || dataType == Void.class || dataType == Void.TYPE) {
                location.getWorld().spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed);
            } else if (BlockData.class.isAssignableFrom(dataType)) {
                location.getWorld().spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed,
                        Material.SNOW_BLOCK.createBlockData());
            } else if (MaterialData.class.isAssignableFrom(dataType)) {
                location.getWorld().spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed,
                        new MaterialData(Material.SNOW_BLOCK));
            } else if (ItemStack.class.isAssignableFrom(dataType)) {
                location.getWorld().spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed,
                        new ItemStack(Material.SNOWBALL));
            } else if (Particle.DustOptions.class.isAssignableFrom(dataType)) {
                location.getWorld().spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed,
                        new Particle.DustOptions(Color.WHITE, 1.0f));
            } else {
                return false;
            }
            return true;
        } catch (IllegalArgumentException | LinkageError exception) {
            return false;
        }
    }

    protected void playConfiguredSound(String key, String fallback, Location location) {
        if (location == null || location.getWorld() == null) return;
        String name = plugin.getConfig().getString(configPath + ".sounds." + key, fallback);
        try {
            location.getWorld().playSound(location, Sound.valueOf(name.toUpperCase(Locale.ROOT)), 1.0f, 0.9f);
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Invalid sound in " + configPath + ".sounds." + key + ": " + name);
        }
    }

    protected ItemStack namedItem(Material material, String displayName) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ChatColor.translateAlternateColorCodes('&', displayName));
            item.setItemMeta(meta);
        }
        return item;
    }

    protected Location blockKey(Location location) {
        return new Location(location.getWorld(), location.getBlockX(), location.getBlockY(), location.getBlockZ());
    }

}
