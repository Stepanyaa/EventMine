package ru.stepanyaa.eventmine.events;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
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
import ru.stepanyaa.eventmine.platform.PlatformTask;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class AirDropHandler implements Listener {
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
    private int flightHeight;
    private volatile int captureProgress;
    private volatile int eventTimeLeft;
    private volatile UUID currentCaptor;
    private volatile long respawnLeft;
    private volatile boolean active;
    private volatile boolean landed;
    private volatile int spawnAttempts;
    private volatile boolean contestedState;

    public AirDropHandler(EventMinePlugin plugin) {
        this.plugin = plugin;
    }

    private String path() { return "events.airdrop."; }

    public void startRespawnTimer() {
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
                plugin.getMessages().broadcast("airdrop-upcoming", Collections.singletonMap("time", formatTime(respawnLeft)));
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
        int surfaceY = world.getHighestBlockYAt(x, z);
        Block ground = world.getBlockAt(x, surfaceY, z);
        if (!isSafeLanding(ground)) {
            retrySpawn("the selected location is unsafe at " + world.getName() + ", " + x + ", " + surfaceY + ", " + z);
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
        plugin.getMessages().broadcast("airdrop-launched");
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
                spawnParticle(world, "CLOUD", null, next, 5, 0.25, 0.2, 0.25, 0.01);
                spawnParticle(world, "FIREWORKS_SPARK", "FIREWORK", next, 3, 0.2, 0.2, 0.2, 0.01);
                spawnParticle(world, "END_ROD", null, next.clone().add(0, 1.4, 0), 2, 0.25, 0.15, 0.25, 0.005);
                spawnParachuteParticles(world, next);
                int particleInterval = Math.max(1, plugin.getConfig().getInt(path() + "flight.particle-interval", 5));
                if (ticks % particleInterval == 0) {
                    spawnParticle(world, "VILLAGER_HAPPY", "HAPPY_VILLAGER", next, 2, 0.3, 0.25, 0.3, 0.01);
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
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * 2.0 * i / 8.0;
            Location point = cargo.clone().add(Math.cos(angle) * radius, height, Math.sin(angle) * radius);
            spawnParticle(world, "CLOUD", null, point, 1, 0.03, 0.03, 0.03, 0.0);
        }
    }

    private void cancelFlightParticles() {
        PlatformTask task = flightTask;
        flightTask = null;
        if (task != null) task.cancel();
    }

    private void retrySpawn(String reason) {
        spawnAttempts++;
        int maximumAttempts = Math.max(1, plugin.getConfig().getInt(path() + "random-spawn.max-attempts", 12));
        plugin.getLogger().warning("Air Drop spawn attempt " + spawnAttempts + " failed: " + reason + ".");
        if (spawnAttempts >= maximumAttempts) {
            spawnAttempts = 0;
            startRespawnTimer();
            return;
        }
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        retrySpawnTask = plugin.getPlatform().runGlobalLater(() -> {
            retrySpawnTask = null;
            spawnDrop();
        }, 20L);
    }

    private boolean isSafeLanding(Block ground) {
        if (ground == null || !ground.getType().isSolid() || ground.isLiquid()) return false;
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
        if (state instanceof Chest) {
            Chest chestState = (Chest) state;
            chestState.setCustomName(plugin.getMessages().colorize("&6&lAIR DROP"));
            chestState.update(true, false);
            Chest liveChest = (Chest) chestBlock.getState();
            Inventory inventory = liveChest.getBlockInventory();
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
            plugin.getLogger().info("Air Drop chest generated " + insertedStacks + " reward stack(s) at " + blockLocation + ".");
        } else {
            plugin.getLogger().severe("Air Drop chest could not be initialized at " + blockLocation);
        }
        center = blockLocation.clone().add(0.5, 0.0, 0.5);
        spawnAttempts = 0;
        captured = false;
        capturedBy = null;
        playSound(center, "land-sound", "ENTITY_GENERIC_EXPLODE", 0.9f, 1.2f);
        timerVisual = spawnTimerVisual(center.clone().add(0.0, 1.45, 0.0));
        refreshNearbyPlayers();
        plugin.getMessages().broadcast("airdrop-landed", Collections.singletonMap("seconds", String.valueOf(Math.max(1, plugin.getConfig().getInt(path() + "capture-duration", 60)))));
        contestedState = false;
        updateTimerVisual();
        startCaptureTimer();
    }

    private void startCaptureTimer() {
        captureTask = plugin.getPlatform().runRegionTimer(center, () -> {
            if (!active || !landed) return;
            eventTimeLeft--;
            if (eventTimeLeft <= 0) {
                plugin.getMessages().broadcast("airdrop-expired");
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
        Player player = event.getPlayer();
        Location to = event.getTo();
        UUID playerId = player.getUniqueId();
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR) {
            nearbyPlayers.remove(playerId);
            nearbyPlayerRefs.remove(playerId);
            nearbyPlayerNames.remove(playerId);
            return;
        }
        if (!to.getWorld().equals(center.getWorld())) {
            nearbyPlayers.remove(playerId);
            nearbyPlayerRefs.remove(playerId);
            nearbyPlayerNames.remove(playerId);
            return;
        }
        double radius = Math.max(1.0, plugin.getConfig().getDouble(path() + "capture-radius", 5.0));
        if (to.distanceSquared(center) <= radius * radius) {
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
            plugin.getMessages().broadcast("airdrop-winner", Collections.singletonMap("player", winnerName));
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
        Particle particle;
        try {
            particle = Particle.valueOf(preferred);
        } catch (IllegalArgumentException exception) {
            if (fallback == null) return;
            try {
                particle = Particle.valueOf(fallback);
            } catch (IllegalArgumentException fallbackException) {
                plugin.getLogger().fine("Air Drop particle is unavailable: " + preferred + " / " + fallback);
                return;
            }
        }
        world.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, speed);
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
    public Location getCenterLocation() { return center == null ? null : center.clone(); }
    public long getRespawnTimeLeft() { return respawnLeft; }
    public int getCaptureProgress() { return captureProgress; }
    public int getEventTimeLeft() { return eventTimeLeft; }
    public int getCaptureDuration() { return Math.max(1, plugin.getConfig().getInt(path() + "capture-duration", 60)); }

    public void manualCreate(CommandSender sender) {
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        retrySpawnTask = null;
        if (respawnTask != null) {
            respawnTask.cancel();
            respawnTask = null;
        }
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
        plugin.getMessages().send(sender, "airdrop-manual-start");
    }

    private void stopEvent() {
        if (respawnTask != null) respawnTask.cancel();
        respawnTask = null;
        if (flightTask != null) flightTask.cancel();
        flightTask = null;
        if (captureTask != null) captureTask.cancel();
        captureTask = null;
        if (cleanupTask != null) cleanupTask.cancel();
        cleanupTask = null;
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
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        retrySpawnTask = null;
        stopEvent();
        plugin.getMessages().send(sender, "airdrop-manual-stop");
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
        if (retrySpawnTask != null) retrySpawnTask.cancel();
        retrySpawnTask = null;
        stopEvent();
    }
}
