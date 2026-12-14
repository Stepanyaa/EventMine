package ru.stepanyaa.eventmine.events;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Color;
import org.bukkit.block.data.BlockData;
import org.bukkit.material.MaterialData;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Chest;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.inventory.InventoryMoveItemEvent;
import org.bukkit.event.inventory.InventoryPickupItemEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import ru.stepanyaa.eventmine.EventMinePlugin;
import ru.stepanyaa.eventmine.SpawnLocationValidator;
import ru.stepanyaa.eventmine.platform.PlatformTask;
import ru.stepanyaa.eventmine.eventapi.EventMineEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class AirDropHandler implements Listener, EventMineEvent {
    private final EventMinePlugin plugin;
    private final Set<UUID> nearbyPlayers = Collections.newSetFromMap(new ConcurrentHashMap<UUID, Boolean>());
    private final Map<UUID, Player> nearbyPlayerRefs = new ConcurrentHashMap<>();
    private final Map<UUID, String> nearbyPlayerNames = new ConcurrentHashMap<>();
    private volatile Location center;
    private volatile Location chestLocation;
    private volatile ArmorStand timerVisual;
    private volatile boolean captured;
    private volatile UUID capturedBy;
    private volatile BlockState previousChestState;
    private final Map<Integer, BlockState> flightBlockOriginals = new ConcurrentHashMap<>();
    private volatile int flightVisualY = Integer.MIN_VALUE;
    private volatile PlatformTask respawnTask;
    private volatile PlatformTask flightTask;
    private volatile PlatformTask captureTask;
    private volatile PlatformTask cleanupTask;
    private volatile PlatformTask retrySpawnTask;
    private volatile PlatformTask winterAmbientTask;
    private int flightHeight;
    private volatile int captureProgress;
    private volatile int eventTimeLeft;
    private volatile UUID currentCaptor;
    private volatile long respawnLeft;
    private volatile boolean active;
    private volatile boolean landed;
    private volatile int spawnAttempts;
    private volatile boolean contestedState;
    private volatile boolean forceWinterTheme;

    public AirDropHandler(EventMinePlugin plugin) {
        this.plugin = plugin;
    }

    private String path() { return "events.airdrop."; }

    private boolean isWinterTheme() {
        return forceWinterTheme || (plugin.getSeasonManager() != null
                && "winter".equalsIgnoreCase(plugin.getSeasonManager().getCurrentSeason().getId()));
    }

    public void startRespawnTimer() {
        if (plugin.getSeasonManager() != null && plugin.getSeasonManager().isSchedulerEnabled()) return;
        if (!plugin.getConfig().getBoolean(path() + "enabled", true)) return;
        if (active || (respawnTask != null && !respawnTask.isCancelled())) return;
        respawnLeft = Math.max(0L, plugin.getConfig().getLong(path() + "respawn-time", 7200L));
        long warning = Math.max(0L, plugin.getConfig().getLong(path() + "broadcast-before", 60L));
        respawnTask = plugin.getPlatform().runGlobalTimer(() -> {
            if (Bukkit.getOnlinePlayers().isEmpty()) return;
            if (respawnLeft <= 0L) {
                PlatformTask task = respawnTask;
                respawnTask = null;
                if (task != null) task.cancel();
                spawnDrop();
                return;
            }
            if (respawnLeft == warning) {
                broadcastTheme("airdrop-upcoming", Collections.singletonMap("time", formatTime(respawnLeft)));
            }
            respawnLeft--;
        }, 20L, 20L);
    }

    public void spawnDrop() {
        if (active) return;
        String worldName = plugin.getConfig().getString(path() + "world", "world");
        World world = Bukkit.getWorld(worldName);
        if (world == null && !Bukkit.getWorlds().isEmpty()) world = Bukkit.getWorlds().get(0);
        if (world == null) {
            plugin.getLogger().severe("Air Drop cannot start because no target world is loaded.");
            startRespawnTimer();
            return;
        }
        int x;
        int z;
        if (plugin.getConfig().getBoolean(path() + "random-spawn.enabled", true)) {
            int radius = Math.max(1, plugin.getConfig().getInt(path() + "random-spawn.radius", 2000));
            int centerX = plugin.getConfig().getInt(path() + "random-spawn.center-x", 0);
            int centerZ = plugin.getConfig().getInt(path() + "random-spawn.center-z", 0);
            x = centerX + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            z = centerZ + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
        } else {
            x = plugin.getConfig().getInt(path() + "fixed-location.x", 0);
            z = plugin.getConfig().getInt(path() + "fixed-location.z", 0);
        }
        final World targetWorld = world;
        final int targetX = x;
        final int targetZ = z;
        Location schedulerAnchor = new Location(targetWorld, targetX + 0.5, targetWorld.getSpawnLocation().getY(), targetZ + 0.5);
        plugin.getPlatform().runRegion(schedulerAnchor, () -> beginFlight(targetWorld, targetX, targetZ));
    }

    private void beginFlight(World world, int x, int z) {
        int surfaceY = SpawnLocationValidator.getGroundY(world, x, z);
        Block ground = world.getBlockAt(x, surfaceY, z);
        if (!isSafeLanding(ground) || !SpawnLocationValidator.isSafeArea(plugin, world, x, surfaceY, z, 1, 1, 4)) {
            retrySpawn("the selected location is unsafe, protected by WorldGuard, on a tree, or lacks a clear landing area at "
                    + world.getName() + ", " + x + ", " + surfaceY + ", " + z);
            return;
        }
        int groundY = surfaceY + 1;
        int minimumY = getMinHeight(world) + 8;
        int maximumY = world.getMaxHeight() - 8;
        if (maximumY <= groundY + 3 || !world.getWorldBorder().isInside(ground.getLocation())) {
            retrySpawn("the selected location is outside the world border or has insufficient vertical space");
            return;
        }
        int configuredHeight = plugin.getConfig().getInt(path() + "flight.start-height", 110);
        flightHeight = Math.min(maximumY, Math.max(groundY + 4, Math.max(minimumY, configuredHeight)));
        center = new Location(world, x + 0.5, groundY, z + 0.5);
        chestLocation = center.clone().add(0, flightHeight - groundY, 0);
        active = true;
        landed = false;
        captureProgress = 0;
        eventTimeLeft = Math.max(1, plugin.getConfig().getInt(path() + "event-time", 300));
        currentCaptor = null;
        nearbyPlayers.clear();
        int flightTicks = Math.max(1, plugin.getConfig().getInt(path() + "flight.duration-seconds", 18)) * 20;
        double descentPerTick = Math.max(0.05, (double) (flightHeight - groundY) / flightTicks);
        flightBlockOriginals.clear();
        flightVisualY = Integer.MIN_VALUE;
        plugin.getLogger().info("Air Drop chest flight started at " + chestLocation.getWorld().getName()
                + " " + x + " " + flightHeight + " " + z + " and will land at Y=" + groundY + ".");
        broadcastTheme("airdrop-launched", Collections.emptyMap());
        playSound(chestLocation, "flight-sound", "ENTITY_PHANTOM_FLAP", 0.8f, 1.1f);
        flightTask = plugin.getPlatform().runRegionTimer(center, new Runnable() {
            private double y = flightHeight;
            private int ticks;

            @Override
            public void run() {
                if (!active || landed) {
                    cancelFlightParticles();
                    restoreFlightBlocks();
                    return;
                }

                y = Math.max(groundY, y - descentPerTick);
                int nextBlockY = Math.max(groundY, (int) Math.floor(y));
                if (nextBlockY != flightVisualY) {
                    if (flightVisualY != Integer.MIN_VALUE) {
                        restoreFlightBlock(flightVisualY);
                    }

                    Block nextBlock = world.getBlockAt(x, nextBlockY, z);
                    if (!nextBlock.isPassable()) {
                        plugin.getLogger().warning("Air Drop flight path is obstructed at "
                                + world.getName() + ", " + x + ", " + nextBlockY + ", " + z
                                + ". The event will be retried at another location.");
                        cancelFlightParticles();
                        restoreFlightBlocks();
                        active = false;
                        landed = false;
                        center = null;
                        chestLocation = null;
                        retrySpawn("the flight path is obstructed");
                        return;
                    }

                    flightBlockOriginals.put(nextBlockY, nextBlock.getState());
                    nextBlock.setType(Material.CHEST, false);
                    if (nextBlock.getType() != Material.CHEST) {
                        restoreFlightBlocks();
                        active = false;
                        landed = false;
                        center = null;
                        chestLocation = null;
                        plugin.getLogger().severe("Could not place the visible Air Drop chest at " + nextBlock.getLocation());
                        retrySpawn("the server refused to place the Air Drop chest block");
                        return;
                    }
                    flightVisualY = nextBlockY;
                }

                ticks++;
                Location next = new Location(world, x + 0.5, y, z + 0.5);
                boolean winter = isWinterTheme();
                String cargoParticle = plugin.getSeasonManager() == null ? "CLOUD"
                        : plugin.getSeasonManager().getVisual("airdrop-particle", "CLOUD");
                spawnParticle(world, cargoParticle, "CLOUD", next, 5, 0.25, 0.2, 0.25, 0.01);
                spawnParticle(world, "FIREWORKS_SPARK", "FIREWORK", next, 3, 0.2, 0.2, 0.2, 0.01);
                spawnParticle(world, "END_ROD", null, next.clone().add(0, 1.4, 0), 2, 0.25, 0.15, 0.25, 0.005);
                spawnParachuteParticles(world, next);
                if (winter) {
                    String snowParticle = plugin.getSeasonManager().getVisual("airdrop-snow-particle", "SNOWFLAKE");
                    spawnParticle(world, snowParticle, "SNOW_SHOVEL", next, 4, 0.7, 0.8, 0.7, 0.01);
                    if (ticks % 40 == 0) {
                        String windName = plugin.getSeasonManager().getVisual("airdrop-wind-sound", "BLOCK_SNOW_STEP");
                        try {
                            world.playSound(next, Sound.valueOf(windName.toUpperCase(Locale.ROOT)), 0.35f, 0.7f);
                        } catch (IllegalArgumentException ignored) {
                        }
                    }
                }
                int particleInterval = Math.max(1, plugin.getConfig().getInt(path() + "flight.particle-interval", 5));
                if (ticks % particleInterval == 0) {
                    spawnParticle(world, winter ? "SNOWFLAKE" : "VILLAGER_HAPPY", "HAPPY_VILLAGER", next, 2, 0.3, 0.25, 0.3, 0.01);
                }

                if (y <= groundY + 0.001) {
                    cancelFlightParticles();
                    landAt(center.clone());
                }
            }
        }, 1L, 1L);
    }

    private void restoreFlightBlock(int y) {
        BlockState original = flightBlockOriginals.remove(y);
        restoreOriginalFlightBlock(original);
        if (flightVisualY == y) {
            flightVisualY = Integer.MIN_VALUE;
        }
    }

    private void restoreFlightBlocks() {
        for (Map.Entry<Integer, BlockState> entry : new ArrayList<>(flightBlockOriginals.entrySet())) {
            BlockState original = flightBlockOriginals.remove(entry.getKey());
            restoreOriginalFlightBlock(original);
        }
        flightVisualY = Integer.MIN_VALUE;
    }

    private void restoreOriginalFlightBlock(BlockState original) {
        if (original == null) return;
        Block block = original.getBlock();
        boolean restored = original.update(true, false);
        if (!restored && block.getType() == Material.CHEST) {
            block.setType(Material.AIR, false);
        }
    }

    private void spawnParachuteParticles(World world, Location cargo) {
        double radius = Math.max(0.5, plugin.getConfig().getDouble(path() + "flight.parachute-particle-radius", 1.45));
        double height = Math.max(0.5, plugin.getConfig().getDouble(path() + "flight.parachute-height", 2.0));
        String parachuteParticle = plugin.getSeasonManager() == null ? "CLOUD"
                : plugin.getSeasonManager().getVisual("parachute-particle", "CLOUD");
        for (int i = 0; i < 12; i++) {
            double angle = Math.PI * 2.0 * i / 12.0;
            Location point = cargo.clone().add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
            spawnParticle(world, parachuteParticle, "CLOUD", point, 1, 0.03, 0.03, 0.03, 0.0);
        }
    }

    private void cancelFlightParticles() {
        PlatformTask task = flightTask;
        flightTask = null;
        if (task != null) task.cancel();
    }

    private void retrySpawn(String reason) {
        spawnAttempts++;
        int maximumAttempts = Math.max(100, plugin.getConfig().getInt(path() + "random-spawn.max-attempts", 120));
        plugin.getLogger().warning("Air Drop spawn attempt " + spawnAttempts + " failed: " + reason + ".");
        if (spawnAttempts >= maximumAttempts) {
            spawnAttempts = 0;
            cancelFlightParticles();
            restoreFlightBlocks();
            removeVisuals();
            if (previousChestState != null && chestLocation != null) restoreChestBlock();
            active = false;
            landed = false;
            captured = false;
            capturedBy = null;
            center = null;
            chestLocation = null;
            previousChestState = null;
            nearbyPlayers.clear();
            nearbyPlayerRefs.clear();
            nearbyPlayerNames.clear();
            currentCaptor = null;
            captureProgress = 0;
            startRespawnTimer();
            return;
        }
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        long retryDelay = Math.max(1L, plugin.getConfig().getLong(path() + "random-spawn.retry-delay-ticks", 10L));
        retrySpawnTask = plugin.getPlatform().runGlobalLater(() -> {
            retrySpawnTask = null;
            spawnDrop();
        }, retryDelay);
    }

    private boolean isSafeLanding(Block ground) {
        if (!SpawnLocationValidator.isSafeGround(ground)) return false;
        if (ground.getY() + 2 >= ground.getWorld().getMaxHeight()) return false;
        Block firstAir = ground.getRelative(0, 1, 0);
        Block secondAir = ground.getRelative(0, 2, 0);
        return firstAir.isPassable() && secondAir.isPassable();
    }

    private int getMinHeight(World world) {
        try {
            Object value = world.getClass().getMethod("getMinHeight").invoke(world);
            return value instanceof Integer ? (Integer) value : 0;
        } catch (ReflectiveOperationException exception) {
            return 0;
        }
    }

    private void landAt(Location location) {
        if (!active || landed) return;
        landed = true;
        cancelFlightParticles();
        Location blockLocation = location.getBlock().getLocation();
        chestLocation = blockLocation.clone();
        Block chestBlock = blockLocation.getBlock();
        previousChestState = flightBlockOriginals.remove(blockLocation.getBlockY());
        restoreFlightBlocks();

        if (chestBlock.getType() != Material.CHEST) {
            if (!chestBlock.isPassable() && chestBlock.getType() != Material.AIR) {
                plugin.getLogger().warning("Air Drop landing block was obstructed at " + blockLocation
                        + ". The event has been cancelled to avoid replacing a world block.");
                active = false;
                landed = false;
                if (previousChestState != null) previousChestState.update(true, false);
                previousChestState = null;
                retrySpawn("the landing block became obstructed");
                return;
            }
            if (previousChestState == null) previousChestState = chestBlock.getState();
            chestBlock.setType(Material.CHEST, false);
        }

        BlockState state = chestBlock.getState();
        if (!(state instanceof Chest)) {
            chestBlock.setType(Material.CHEST, false);
            state = chestBlock.getState();
        }
        if (!(state instanceof Chest)) {
            plugin.getLogger().severe("Air Drop reached its landing point, but Bukkit did not create a chest blockstate at " + blockLocation + ". Retrying the event.");
            active = false;
            landed = false;
            if (previousChestState != null) previousChestState.update(true, false);
            previousChestState = null;
            center = null;
            chestLocation = null;
            retrySpawn("the landing chest blockstate could not be initialized");
            return;
        }
        Chest chestState = (Chest) state;
        chestState.setCustomName(plugin.getMessages().colorize("&6&lAIR DROP"));
        chestState.update(true, false);
        BlockState refreshedState = chestBlock.getState();
        if (!(refreshedState instanceof Chest)) {
            plugin.getLogger().severe("Air Drop chest state disappeared during initialization at " + blockLocation + ". Retrying the event.");
            active = false;
            landed = false;
            if (previousChestState != null) previousChestState.update(true, false);
            previousChestState = null;
            center = null;
            chestLocation = null;
            retrySpawn("the landing chest state disappeared");
            return;
        }
        Inventory inventory = ((Chest) refreshedState).getBlockInventory();
        inventory.clear();
        List<ItemStack> loot = plugin.getRewardManager("airdrop").rollLootGuaranteed();
        if (loot.isEmpty()) {
            plugin.getLogger().severe("Air Drop landed, but its reward table returned no items. Check plugins/EventMine/rewards/airdrop.yml.");
        }
        int insertedStacks = 0;
        for (ItemStack item : loot) {
            if (item == null || item.getType() == Material.AIR || item.getAmount() <= 0) continue;
            Map<Integer, ItemStack> leftovers = inventory.addItem(item.clone());
            insertedStacks++;
            for (ItemStack leftover : leftovers.values()) {
                blockLocation.getWorld().dropItemNaturally(blockLocation.clone().add(0.5, 0.5, 0.5), leftover);
            }
        }
        plugin.getLogger().info("Air Drop successfully landed and initialized at " + blockLocation
                + " with " + insertedStacks + " reward stack(s). Capture timer started.");
        center = blockLocation.clone().add(0.5, 0.0, 0.5);
        if (isWinterTheme()) startWinterAmbient(center);
        spawnAttempts = 0;
        captured = false;
        capturedBy = null;
        playSound(center, "land-sound", "ENTITY_GENERIC_EXPLODE", 0.9f, 1.2f);
        timerVisual = spawnTimerVisual(center.clone().add(0.0, 1.45, 0.0));
        refreshNearbyPlayers();
        broadcastTheme("airdrop-landed", Collections.singletonMap("seconds", String.valueOf(Math.max(1, plugin.getConfig().getInt(path() + "capture-duration", 60)))));
        contestedState = false;
        updateTimerVisual();
        startCaptureTimer();
    }

    private void startCaptureTimer() {
        if (captureTask != null) captureTask.cancel();
        captureTask = plugin.getPlatform().runRegionTimer(center, () -> {
            if (!active || !landed) return;
            refreshNearbyPlayers();
            eventTimeLeft--;
            if (eventTimeLeft <= 0) {
                broadcastTheme("airdrop-expired", Collections.emptyMap());
                finish(null);
                return;
            }
            int players = nearbyPlayers.size();
            if (players == 1) {
                contestedState = false;
                UUID only = nearbyPlayers.iterator().next();
                if (!only.equals(currentCaptor)) {
                    currentCaptor = only;
                    captureProgress = 0;
                    Player captor = nearbyPlayerRefs.get(only);
                    if (captor != null) {
                        playSound(center, "capture-start-sound", "BLOCK_BEACON_ACTIVATE", 0.8f, 1.2f);
                    }
                }
                captureProgress++;
                int required = Math.max(1, plugin.getConfig().getInt(path() + "capture-duration", 60));
                if (captureProgress >= required) {
                    finish(only);
                    return;
                }
            } else {
                if (players > 1 && !contestedState) {
                    playSound(center, "capture-contested-sound", "BLOCK_BEACON_DEACTIVATE", 0.8f, 0.9f);
                }
                contestedState = players > 1;
                currentCaptor = null;
                captureProgress = 0;
            }
            updateTimerVisual();
        }, 20L, 20L);
    }

    private ArmorStand spawnTimerVisual(Location location) {
        ArmorStand stand = location.getWorld().spawn(location, ArmorStand.class);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setInvulnerable(true);
        stand.setMarker(true);
        stand.setPersistent(false);
        stand.addScoreboardTag("eventmine_airdrop_visual");
        stand.setCustomNameVisible(true);
        stand.setCustomName(plugin.getMessages().colorize("&6&lAIR DROP &7| &fPreparing"));
        return stand;
    }

    private void updateTimerVisual() {
        ArmorStand stand = timerVisual;
        if (stand == null || !landed) return;
        String label;
        if (captured) {
            label = plugin.getConfig().getString(path() + "hologram.claimed", "&6&lCLAIMED &7| &fOpen the chest");
        } else if (nearbyPlayers.size() > 1) {
            label = plugin.getConfig().getString(path() + "hologram.contested", "&c&lCONTESTED!");
        } else if (nearbyPlayers.size() == 1) {
            int remaining = Math.max(0, getCaptureDuration() - captureProgress);
            label = plugin.getConfig().getString(path() + "hologram.capturing", "&a&lCAPTURING &7| &f%time%");
            label = label.replace("%time%", formatTime(remaining));
        } else {
            label = plugin.getConfig().getString(path() + "hologram.waiting", "&6&lAIR DROP &7| &f%time%");
            label = label.replace("%time%", formatTime(eventTimeLeft));
        }
        final String renderedLabel = plugin.getMessages().colorize(label);
        plugin.getPlatform().runEntity(stand, () -> {
            if (stand.isValid()) stand.setCustomName(renderedLabel);
        });
    }

    private void refreshNearbyPlayers() {
        plugin.getPlatform().runGlobal(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.getPlatform().runEntity(player, () -> {
                    if (!active || !landed || center == null) return;
                    if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
                        nearbyPlayers.remove(player.getUniqueId());
                        nearbyPlayerRefs.remove(player.getUniqueId());
                        nearbyPlayerNames.remove(player.getUniqueId());
                        return;
                    }
                    Location location = player.getLocation();
                    UUID playerId = player.getUniqueId();
                    if (!location.getWorld().equals(center.getWorld())) {
                        nearbyPlayers.remove(playerId);
                        nearbyPlayerRefs.remove(playerId);
                        nearbyPlayerNames.remove(playerId);
                        return;
                    }
                    double radius = Math.max(1.0, plugin.getConfig().getDouble(path() + "capture-radius", 5.0));
                    if (location.distanceSquared(center) <= radius * radius) {
                        nearbyPlayers.add(playerId);
                        nearbyPlayerRefs.put(playerId, player);
                        nearbyPlayerNames.put(playerId, player.getName());
                    } else {
                        nearbyPlayers.remove(playerId);
                        nearbyPlayerRefs.remove(playerId);
                        nearbyPlayerNames.remove(playerId);
                    }
                });
            }
        });
    }

    @EventHandler
    public void onPlayerMove(PlayerMoveEvent event) {
        if (!active || !landed || center == null || event.getTo() == null) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) return;
        updateNearbyPlayer(event.getPlayer(), event.getTo());
    }

    @EventHandler
    public void onPlayerTeleport(org.bukkit.event.player.PlayerTeleportEvent event) {
        if (!active || !landed || center == null || event.getTo() == null) return;
        updateNearbyPlayer(event.getPlayer(), event.getTo());
    }

    private void updateNearbyPlayer(Player player, Location location) {
        UUID playerId = player.getUniqueId();
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR || location == null
                || center == null || !location.getWorld().equals(center.getWorld())) {
            nearbyPlayers.remove(playerId);
            nearbyPlayerRefs.remove(playerId);
            nearbyPlayerNames.remove(playerId);
            return;
        }
        double radius = Math.max(1.0, plugin.getConfig().getDouble(path() + "capture-radius", 5.0));
        if (location.distanceSquared(center) <= radius * radius) {
            nearbyPlayers.add(playerId);
            nearbyPlayerRefs.put(playerId, player);
            nearbyPlayerNames.put(playerId, player.getName());
        } else {
            nearbyPlayers.remove(playerId);
            nearbyPlayerRefs.remove(playerId);
            nearbyPlayerNames.remove(playerId);
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        removeNearbyPlayer(event.getPlayer());
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent event) {
        removeNearbyPlayer(event.getEntity());
    }

    private void removeNearbyPlayer(Player player) {
        UUID playerId = player.getUniqueId();
        nearbyPlayers.remove(playerId);
        nearbyPlayerRefs.remove(playerId);
        nearbyPlayerNames.remove(playerId);
    }


    @EventHandler
    public void onAreaBlockPlace(org.bukkit.event.block.BlockPlaceEvent event) {
        if (!active || !landed || center == null || plugin.hasAdminPermission(event.getPlayer())) return;
        double radius = Math.max(0.0, plugin.getConfig().getDouble(path() + "protection.radius", 8.0));
        if (event.getBlock().getLocation().getWorld().equals(center.getWorld())
                && event.getBlock().getLocation().distanceSquared(center) <= radius * radius) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAirDropInventoryMove(InventoryMoveItemEvent event) {
        if (!plugin.getConfig().getBoolean(path() + "protection.prevent-hopper-transfer", true)) return;
        if (isAirDropChestInventory(event.getSource()) || isAirDropChestInventory(event.getDestination())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = org.bukkit.event.EventPriority.HIGHEST, ignoreCancelled = true)
    public void onAirDropHopperPickup(InventoryPickupItemEvent event) {
        if (!plugin.getConfig().getBoolean(path() + "protection.prevent-hopper-pickup", true)) return;
        if (!active || center == null || !landed) return;
        Location itemLocation = event.getItem().getLocation();
        if (isInsideAirDropProtection(itemLocation)) {
            event.setCancelled(true);
        }
    }

    private boolean isAirDropChestInventory(Inventory inventory) {
        if (inventory == null) return false;
        Location location = inventory.getLocation();
        return isAirDropChestBlock(location);
    }

    private boolean isAirDropChestBlock(Location location) {
        if (!active || center == null || location == null || location.getWorld() == null
                || !location.getWorld().equals(center.getWorld())) return false;
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        if (landed && chestLocation != null) {
            return x == chestLocation.getBlockX() && y == chestLocation.getBlockY()
                    && z == chestLocation.getBlockZ();
        }
        return !landed && flightVisualY != Integer.MIN_VALUE
                && x == center.getBlockX() && z == center.getBlockZ() && y == flightVisualY;
    }

    private boolean isInsideAirDropProtection(Location location) {
        if (!active || !landed || center == null || location == null || location.getWorld() == null
                || !location.getWorld().equals(center.getWorld())) return false;
        double radius = Math.max(1.0, plugin.getConfig().getDouble(path() + "protection.radius", 8.0));
        return location.distanceSquared(center) <= radius * radius;
    }

    @EventHandler
    public void onAreaBlockBreak(BlockBreakEvent event) {
        if (active && !landed && center != null && flightVisualY != Integer.MIN_VALUE
                && event.getBlock().getWorld().equals(center.getWorld())
                && event.getBlock().getX() == center.getBlockX()
                && event.getBlock().getZ() == center.getBlockZ()
                && event.getBlock().getY() == flightVisualY) {
            event.setCancelled(true);
            return;
        }
        if (!active || !landed || center == null || plugin.hasAdminPermission(event.getPlayer())) return;
        if (chestLocation != null && event.getBlock().getLocation().equals(chestLocation)) {
            event.setCancelled(true);
            return;
        }
        double radius = Math.max(0.0, plugin.getConfig().getDouble(path() + "protection.radius", 8.0));
        if (event.getBlock().getLocation().getWorld().equals(center.getWorld())
                && event.getBlock().getLocation().distanceSquared(center) <= radius * radius) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChestInteract(PlayerInteractEvent event) {
        if (active && !landed && center != null && flightVisualY != Integer.MIN_VALUE
                && event.getClickedBlock() != null
                && event.getClickedBlock().getWorld().equals(center.getWorld())
                && event.getClickedBlock().getX() == center.getBlockX()
                && event.getClickedBlock().getZ() == center.getBlockZ()
                && event.getClickedBlock().getY() == flightVisualY) {
            event.setCancelled(true);
            return;
        }
        if (!active || !landed || chestLocation == null || event.getClickedBlock() == null) return;
        if (!event.getClickedBlock().getLocation().equals(chestLocation)) return;
        if (!captured) {
            event.setCancelled(true);
            plugin.getMessages().send(event.getPlayer(), themedMessageKey("airdrop-capture-required"),
                    Collections.singletonMap("seconds", String.valueOf(getCaptureDuration())));
            return;
        }
        if (plugin.getConfig().getBoolean(path() + "chest.only-winner-can-open", false)
                && capturedBy != null && !capturedBy.equals(event.getPlayer().getUniqueId())
                && !plugin.hasAdminPermission(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onChestBreak(BlockBreakEvent event) {
        if (!active || !landed || chestLocation == null) return;
        if (event.getBlock().getLocation().equals(chestLocation)) event.setCancelled(true);
    }

    private void finish(UUID winnerId) {
        if (!active) return;
        if (winnerId != null) {
            if (captured) return;
            captured = true;
            capturedBy = winnerId;
            if (captureTask != null) captureTask.cancel();
            captureTask = null;
            String winnerName = nearbyPlayerNames.getOrDefault(winnerId, "Unknown");
            broadcastTheme("airdrop-winner", Collections.singletonMap("player", winnerName));
            playSound(center, "capture-complete-sound", "UI_TOAST_CHALLENGE_COMPLETE", 1.0f, 1.0f);
            nearbyPlayers.clear();
            nearbyPlayerRefs.clear();
            nearbyPlayerNames.clear();
            currentCaptor = winnerId;
            updateTimerVisual();
            long openDuration = Math.max(1L, plugin.getConfig().getLong(path() + "chest.open-duration", 180L));
            cleanupTask = plugin.getPlatform().runRegionLater(center, this::endEventAndRestore, openDuration * 20L);
            return;
        }
        if (captureTask != null) captureTask.cancel();
        captureTask = null;
        if (flightTask != null) flightTask.cancel();
        flightTask = null;
        playSound(center, "capture-fail-sound", "BLOCK_ANVIL_LAND", 0.8f, 0.8f);
        removeVisuals();
        nearbyPlayers.clear();
        nearbyPlayerRefs.clear();
        nearbyPlayerNames.clear();
        currentCaptor = null;
        cleanupTask = plugin.getPlatform().runRegionLater(center, this::endEventAndRestore, 40L);
    }

    private void endEventAndRestore() {
        removeVisuals();
        restoreChestBlock();
        cleanupTask = null;
        cancelWinterAmbient();
        active = false;
        center = null;
        chestLocation = null;
        previousChestState = null;
        landed = false;
        captured = false;
        capturedBy = null;
        captureProgress = 0;
        currentCaptor = null;
        nearbyPlayers.clear();
        nearbyPlayerRefs.clear();
        nearbyPlayerNames.clear();
        contestedState = false;
        forceWinterTheme = false;
        startRespawnTimer();
    }

    private void restoreChestBlock() {
        if (chestLocation == null || previousChestState == null) return;
        boolean restored = previousChestState.update(true, false);
        if (!restored && chestLocation.getBlock().getType() == Material.CHEST) {
            chestLocation.getBlock().setType(Material.AIR, false);
        }
    }

    private void removeVisuals() {
        restoreFlightBlocks();
        ArmorStand stand = timerVisual;
        timerVisual = null;
        if (stand != null) {
            try {
                plugin.getPlatform().runEntity(stand, () -> {
                    if (stand.isValid()) stand.remove();
                });
            } catch (RuntimeException exception) {
                plugin.getLogger().warning("Could not schedule Air Drop hologram removal: " + exception.getMessage());
            }
        }
    }

    private void spawnParticle(World world, String preferred, String fallback, Location location,
                               int count, double offsetX, double offsetY, double offsetZ, double speed) {
        if (trySpawnParticle(world, preferred, location, count, offsetX, offsetY, offsetZ, speed)) return;

        String snowAlternative = null;
        if ("SNOWFLAKE".equalsIgnoreCase(preferred)) snowAlternative = "SNOW_SHOVEL";
        else if ("SNOW_SHOVEL".equalsIgnoreCase(preferred)) snowAlternative = "SNOWFLAKE";
        if (snowAlternative != null && trySpawnParticle(world, snowAlternative, location, count,
                offsetX, offsetY, offsetZ, speed)) return;

        if (fallback != null && !fallback.equalsIgnoreCase(preferred)
                && !fallback.equalsIgnoreCase(snowAlternative)
                && trySpawnParticle(world, fallback, location, count, offsetX, offsetY, offsetZ, speed)) return;
        if (!"CLOUD".equalsIgnoreCase(preferred) && !"CLOUD".equalsIgnoreCase(fallback)
                && !"CLOUD".equalsIgnoreCase(snowAlternative)) {
            trySpawnParticle(world, "CLOUD", location, count, offsetX, offsetY, offsetZ, speed);
        }
    }

    private boolean trySpawnParticle(World world, String particleName, Location location,
                                     int count, double offsetX, double offsetY, double offsetZ, double speed) {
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
                world.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed);
            } else if (BlockData.class.isAssignableFrom(dataType)) {
                BlockData data = Material.SNOW_BLOCK.createBlockData();
                world.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed, data);
            } else if (MaterialData.class.isAssignableFrom(dataType)) {
                MaterialData data = new MaterialData(Material.SNOW_BLOCK);
                world.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed, data);
            } else if (ItemStack.class.isAssignableFrom(dataType)) {
                ItemStack data = new ItemStack(Material.SNOWBALL);
                world.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed, data);
            } else if (Particle.DustOptions.class.isAssignableFrom(dataType)) {
                Particle.DustOptions data = new Particle.DustOptions(Color.WHITE, 1.0f);
                world.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed, data);
            } else {
                plugin.getLogger().fine("Unsupported Air Drop particle data type for " + particle.name() + ": " + dataType.getName());
                return false;
            }
            return true;
        } catch (IllegalArgumentException | LinkageError exception) {
            plugin.getLogger().fine("Could not spawn Air Drop particle " + particle.name() + ": " + exception.getMessage());
            return false;
        }
    }

    private void startWinterAmbient(Location location) {
        cancelWinterAmbient();
        if (!plugin.getConfig().getBoolean(path() + "snow-ambient.enabled", true)) return;
        if (location == null || location.getWorld() == null) return;
        int interval = Math.max(1, plugin.getConfig().getInt(path() + "snow-ambient.interval-ticks", 5));
        winterAmbientTask = plugin.getPlatform().runRegionTimer(location, new Runnable() {
            private int ticks;

            @Override
            public void run() {
                Location eventCenter = center;
                if (!active || !landed || eventCenter == null || !isWinterTheme()) {
                    cancelWinterAmbient();
                    return;
                }
                ticks++;
                String preferred = plugin.getConfig().getString(path() + "snow-ambient.particle", "SNOWFLAKE");
                int count = Math.max(1, plugin.getConfig().getInt(path() + "snow-ambient.count", 8));
                double radius = Math.max(0.5, plugin.getConfig().getDouble(path() + "snow-ambient.radius", 2.4));
                double height = Math.max(0.5, plugin.getConfig().getDouble(path() + "snow-ambient.height", 2.8));
                Location particleCenter = eventCenter.clone().add(0.0, 1.25, 0.0);
                for (int i = 0; i < count; i++) {
                    double angle = (Math.PI * 2.0 * i / count) + (ticks * 0.12);
                    double r = radius * (0.45 + ThreadLocalRandom.current().nextDouble() * 0.55);
                    Location point = particleCenter.clone().add(Math.cos(angle) * r,
                            ThreadLocalRandom.current().nextDouble(0.0, height), Math.sin(angle) * r);
                    spawnParticle(point.getWorld(), preferred, "CLOUD", point, 1, 0.04, 0.08, 0.04, 0.0);
                }
            }
        }, 1L, interval);
    }

    private void cancelWinterAmbient() {
        PlatformTask task = winterAmbientTask;
        winterAmbientTask = null;
        if (task != null) task.cancel();
    }

    private String themedMessageKey(String key) {
        return isWinterTheme() ? key + "-winter" : key;
    }

    private void broadcastTheme(String key, Map<String, String> placeholders) {
        String messageKey = themedMessageKey(key);
        if ("airdrop-launched".equals(key)) plugin.getMessages().broadcastEvent(messageKey, placeholders);
        else plugin.getMessages().broadcast(messageKey, placeholders);
    }

    private void playSound(Location location, String key, String fallback, float volume, float pitch) {
        String soundName = plugin.getConfig().getString(path() + "sounds." + key, fallback);
        if (soundName == null || soundName.trim().isEmpty()) soundName = fallback;
        try {
            Sound sound = Sound.valueOf(soundName.toUpperCase(Locale.ROOT));
            float configuredVolume = (float) plugin.getConfig().getDouble(path() + "sounds.volume", 0.9);
            float configuredPitch = (float) plugin.getConfig().getDouble(path() + "sounds.pitch", 1.0);
            location.getWorld().playSound(location, sound, Math.max(0.0f, volume * configuredVolume),
                    Math.max(0.01f, pitch * configuredPitch));
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Invalid Air Drop sound: " + soundName);
        }
    }

    private String formatTime(long seconds) {
        long minutes = Math.max(0L, seconds) / 60L;
        long remainder = Math.max(0L, seconds) % 60L;
        return String.format("%02d:%02d", minutes, remainder);
    }

    public boolean isActive() { return active; }

    @Override public String getId() { return "airdrop"; }
    @Override public String getDisplayName() { return plugin.getConfig().getString(path() + "name", "Air Drop"); }
    @Override public boolean isEnabled() { return plugin.getConfig().getBoolean(path() + "enabled", true); }
    @Override public boolean isBusy() { return active || center != null || (retrySpawnTask != null && !retrySpawnTask.isCancelled()); }
    @Override public void startAutomatically() {
        if (respawnTask != null) respawnTask.cancel();
        respawnTask = null;
        forceWinterTheme = false;
        spawnDrop();
    }

    public Location getCenterLocation() { return center == null ? null : center.clone(); }
    public long getRespawnTimeLeft() { return respawnLeft; }
    public int getCaptureProgress() { return captureProgress; }
    public int getEventTimeLeft() { return eventTimeLeft; }
    public int getCaptureDuration() { return Math.max(1, plugin.getConfig().getInt(path() + "capture-duration", 60)); }

    public void manualCreate(CommandSender sender) {
        manualCreate(sender, false);
    }

    public void manualCreateWinter(CommandSender sender) {
        manualCreate(sender, true);
    }

    private void manualCreate(CommandSender sender, boolean winterTheme) {
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        retrySpawnTask = null;
        if (respawnTask != null) {
            respawnTask.cancel();
            respawnTask = null;
        }
        forceWinterTheme = winterTheme;
        spawnAttempts = 0;
        if (active || center != null) {
            stopEvent();
            retrySpawnTask = plugin.getPlatform().runGlobalLater(() -> {
                retrySpawnTask = null;
                spawnDrop();
            }, 20L);
        } else {
            plugin.getPlatform().executeGlobal(this::spawnDrop);
        }
        plugin.getMessages().send(sender, winterTheme ? "airdrop-winter-manual-start" : "airdrop-manual-start");
    }

    private void stopEvent() {
        cancelWinterAmbient();
        if (respawnTask != null) respawnTask.cancel();
        respawnTask = null;
        if (flightTask != null) flightTask.cancel();
        flightTask = null;
        if (captureTask != null) captureTask.cancel();
        captureTask = null;
        if (cleanupTask != null) cleanupTask.cancel();
        cleanupTask = null;
        cancelWinterAmbient();
        active = false;
        landed = false;
        captured = false;
        capturedBy = null;
        spawnAttempts = 0;
        nearbyPlayers.clear();
        nearbyPlayerRefs.clear();
        nearbyPlayerNames.clear();
        currentCaptor = null;
        contestedState = false;
        if (center != null) plugin.getPlatform().runRegion(center, () -> {
            removeVisuals();
            restoreChestBlock();
            center = null;
            chestLocation = null;
            previousChestState = null;
            captureProgress = 0;
        });
    }

    public void manualRemove(CommandSender sender) {
        String messageKey = themedMessageKey("airdrop-manual-stop");
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        retrySpawnTask = null;
        stopEvent();
        forceWinterTheme = false;
        plugin.getMessages().send(sender, messageKey);
    }

    public void teleportPlayer(Player player) {
        if (center == null) {
            plugin.getMessages().send(player, "event-not-active");
            return;
        }
        Location target = center.clone().add(0.5, 2.0, 0.5);
        plugin.getPlatform().runEntity(player, () -> {
            if (plugin.getPlatform().teleport(player, target)) plugin.getMessages().send(player, "teleported");
        });
    }

    public void onDisable() {
        cancelWinterAmbient();
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        retrySpawnTask = null;
        stopEvent();
    }
}
