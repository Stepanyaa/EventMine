package ru.stepanyaa.eventmine.events.winter;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.entity.ArmorStand;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import ru.stepanyaa.eventmine.EventMinePlugin;
import ru.stepanyaa.eventmine.SpawnLocationValidator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class IceVaultHandler extends AbstractSeasonalEvent {
    private volatile Location coreLocation;
    private volatile int remainingHits;
    private volatile ArmorStand coreHologramTitle;
    private volatile ArmorStand coreHologramHint;

    public IceVaultHandler(EventMinePlugin plugin) {
        super(plugin, "ice_vault", "events.ice_vault");
    }

    @Override
    protected void buildStructure(Location origin) {
        int radius = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.radius", 4));
        int wallHeight = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.wall-height", 4));
        int floorY = origin.getBlockY() - 1;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                Location floorLocation = origin.clone().add(x, -1, z);
                int groundY = SpawnLocationValidator.getGroundY(origin.getWorld(), floorLocation.getBlockX(), floorLocation.getBlockZ());
                for (int supportY = floorY - 1; supportY > groundY; supportY--) {
                    placeEventBlock(new Location(origin.getWorld(), floorLocation.getBlockX(), supportY, floorLocation.getBlockZ()), Material.PACKED_ICE);
                }
                placeEventBlock(floorLocation, Material.PACKED_ICE);
                placeEventBlock(origin.clone().add(x, wallHeight, z), Material.SNOW_BLOCK);
                for (int y = 0; y < wallHeight; y++) {
                    boolean wall = Math.abs(x) == radius || Math.abs(z) == radius;
                    if (!wall) continue;
                    boolean doorway = z == -radius && Math.abs(x) <= 1 && y <= 1;
                    if (!doorway) {
                        Material wallMaterial = y == wallHeight - 1 ? Material.SNOW_BLOCK : Material.PACKED_ICE;
                        placeEventBlock(origin.clone().add(x, y, z), wallMaterial);
                    }
                }
            }
        }
        coreLocation = blockKey(origin.clone());
        placeEventBlock(coreLocation, Material.BLUE_ICE);
        remainingHits = Math.max(1, plugin.getConfig().getInt(configPath + ".core.hits", 80));
        spawnCoreHologram(coreLocation.clone().add(0.5, 1.25, 0.5));
    }

    @EventHandler
    public void onVaultBlockBreak(BlockBreakEvent event) {
        if (!active || event.isCancelled()) return;
        Location key = blockKey(event.getBlock().getLocation());
        if (!eventBlocks.contains(key)) return;
        event.setCancelled(true);
        event.setDropItems(false);
        if (coreLocation != null && coreLocation.equals(key)) {
            if (!isPickaxe(event.getPlayer().getInventory().getItemInMainHand().getType())) {
                plugin.getMessages().send(event.getPlayer(), "pickaxe-only");
                return;
            }
            remainingHits = Math.max(0, remainingHits - 1);
            playConfiguredSound("core-hit-sound", "BLOCK_GLASS_HIT", key);
            updateCoreBossBar();
            if (remainingHits <= 0) {
                dropRewards(event.getPlayer(), key);
                finish(true, event.getPlayer(), false);
            }
            return;
        }
        playConfiguredSound("wall-hit-sound", "BLOCK_GLASS_HIT", key);
        plugin.getMessages().send(event.getPlayer(), "ice-vault-protected");
    }

    @EventHandler
    public void onVaultBlockPlace(BlockPlaceEvent event) {
        if (!active || center == null || event.isCancelled()) return;

        if (!isBlockPlacementAllowed(event.getBlockPlaced().getLocation())) {
            event.setCancelled(true);
            return;
        }

        if (event instanceof BlockMultiPlaceEvent) {
            for (BlockState state : ((BlockMultiPlaceEvent) event).getReplacedBlockStates()) {
                if (!isBlockPlacementAllowed(state.getLocation())) {
                    event.setCancelled(true);
                    return;
                }
            }
        }
    }

    private boolean isBlockPlacementAllowed(Location placed) {
        if (placed.getWorld() == null || !placed.getWorld().equals(center.getWorld())) return true;
        if (isInsideVault(placed) || isInsideEntrancePassage(placed)) return false;

        if (plugin.getConfig().getBoolean(configPath + ".protection.entry-build-enabled", true)
                && isFrontBuildArea(placed)) return true;

        double radius = Math.max(4.0, plugin.getConfig().getDouble(configPath + ".protection.radius", 12.0));
        return placed.distanceSquared(center) > radius * radius;
    }

    private boolean isInsideVault(Location location) {
        int radius = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.radius", 4));
        int wallHeight = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.wall-height", 4));
        int dx = location.getBlockX() - center.getBlockX();
        int dz = location.getBlockZ() - center.getBlockZ();
        int relativeY = location.getBlockY() - center.getBlockY();
        return Math.abs(dx) < radius && Math.abs(dz) < radius
                && relativeY >= 0 && relativeY < wallHeight;
    }

    private boolean isInsideEntrancePassage(Location location) {
        int radius = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.radius", 4));
        int depth = Math.max(1, plugin.getConfig().getInt(configPath + ".protection.entry-build-depth", 4));
        int clearHalfWidth = Math.max(1, plugin.getConfig().getInt(configPath + ".protection.entry-clear-width", 1));
        int dx = location.getBlockX() - center.getBlockX();
        int dz = location.getBlockZ() - center.getBlockZ();
        int relativeY = location.getBlockY() - center.getBlockY();
        return Math.abs(dx) <= clearHalfWidth
                && dz >= -radius - depth && dz <= -radius + 2
                && relativeY >= 0 && relativeY <= 2;
    }

    private boolean isFrontBuildArea(Location location) {
        int radius = Math.max(3, plugin.getConfig().getInt(configPath + ".structure.radius", 4));
        int depth = Math.max(1, plugin.getConfig().getInt(configPath + ".protection.entry-build-depth", 4));
        int clearHalfWidth = Math.max(1, plugin.getConfig().getInt(configPath + ".protection.entry-clear-width", 1));
        int dx = location.getBlockX() - center.getBlockX();
        int dz = location.getBlockZ() - center.getBlockZ();
        return Math.abs(dx) <= radius
                && Math.abs(dx) > clearHalfWidth
                && dz >= -radius - depth && dz <= -radius - 1;
    }

    private boolean isPickaxe(Material material) {
        return material.name().endsWith("_PICKAXE");
    }

    private void spawnCoreHologram(Location location) {
        plugin.getPlatform().runRegion(location, () -> {
            if (!active || coreLocation == null || coreHologramTitle != null || coreHologramHint != null) return;
            ArmorStand title = spawnHologramLine(location.clone().add(0, 0.35, 0), getCoreHologramTitle());
            ArmorStand hint = spawnHologramLine(location.clone().add(0, -0.05, 0), getCoreHologramText());
            coreHologramTitle = title;
            coreHologramHint = hint;
        });
    }

    private ArmorStand spawnHologramLine(Location location, String text) {
        ArmorStand stand = location.getWorld().spawn(location, ArmorStand.class);
        stand.setVisible(false);
        stand.setGravity(false);
        stand.setInvulnerable(true);
        stand.setMarker(true);
        stand.setPersistent(false);
        stand.setCustomNameVisible(true);
        stand.setCustomName(text);
        stand.addScoreboardTag("eventmine_ice_vault_core");
        return stand;
    }

    private String getCoreHologramTitle() {
        String text = plugin.getConfig().getString(configPath + ".core.hologram",
                "&b&lICE CORE");
        if ("&b&lICE CORE &7| &f%hits% hits".equalsIgnoreCase(text)) {
            text = "&b&lICE CORE";
        }
        return plugin.getMessages().colorize(text.replace("%hits%", String.valueOf(remainingHits)));
    }

    private String getCoreHologramText() {
        String text = plugin.getConfig().getString(configPath + ".core.hologram-hint",
                "&fBreak the core to claim rewards &7(%hits% hits)");
        return plugin.getMessages().colorize(text.replace("%hits%", String.valueOf(remainingHits)));
    }

    private void updateCoreBossBar() {
        String title = getBossBarTitle();
        plugin.getPlatform().executeGlobal(() -> {
            if (bossBar != null) bossBar.setTitle(title);
        });
        ArmorStand titleHologram = coreHologramTitle;
        if (titleHologram != null) {
            plugin.getPlatform().runEntity(titleHologram, () -> {
                if (coreHologramTitle == titleHologram && titleHologram.isValid()) {
                    titleHologram.setCustomName(getCoreHologramTitle());
                }
            });
        }
        ArmorStand hintHologram = coreHologramHint;
        if (hintHologram != null) {
            plugin.getPlatform().runEntity(hintHologram, () -> {
                if (coreHologramHint == hintHologram && hintHologram.isValid()) {
                    hintHologram.setCustomName(getCoreHologramText());
                }
            });
        }
    }

    private void removeCoreHologram() {
        ArmorStand title = coreHologramTitle;
        ArmorStand hint = coreHologramHint;
        coreHologramTitle = null;
        coreHologramHint = null;
        removeHologramLine(title);
        removeHologramLine(hint);
    }

    private void removeHologramLine(ArmorStand hologram) {
        if (hologram == null) return;
        plugin.getPlatform().runEntity(hologram, () -> {
            if (hologram.isValid()) hologram.remove();
        });
    }

    private void dropRewards(Player player, Location location) {
        List<ItemStack> dropped = plugin.getRewardManager("ice_vault").rollLootGuaranteed();
        for (ItemStack item : dropped) {
            if (item != null && item.getType() != Material.AIR && item.getAmount() > 0) {
                location.getWorld().dropItemNaturally(location.clone().add(0.5, 0.5, 0.5), item);
            }
        }
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("player", player.getName());
        placeholders.put("amount", String.valueOf(dropped.size()));
        plugin.getMessages().broadcast("ice-vault-looted", placeholders);
    }

    @Override
    protected void onTimeExpired() {
        plugin.getMessages().broadcast("ice-vault-expired");
        finish(false, null, false);
    }

    @Override
    protected void onFinished(boolean success, Player player) {
        removeCoreHologram();
        if (!success) plugin.getMessages().broadcast("ice-vault-closed");
        plugin.getMessages().broadcast("seasonal-cleanup-start");
    }

    @Override
    protected String getBossBarTitle() {
        String title = plugin.getConfig().getString(configPath + ".bossbar.title", "&b&lICE VAULT &7| &f%hits% hits");
        title = title.replace("%hits%", String.valueOf(remainingHits));
        return plugin.getMessages().colorize(title);
    }

    @Override
    public void manualCreate(CommandSender sender) {
        super.manualCreate(sender);
    }

    @Override
    public void onDisable() {
        removeCoreHologram();
        super.onDisable();
        coreLocation = null;
        remainingHits = 0;
    }
}
