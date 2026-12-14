package ru.stepanyaa.eventmine.events.winter;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.inventory.ItemStack;
import ru.stepanyaa.eventmine.EventMinePlugin;
import ru.stepanyaa.eventmine.SpawnLocationValidator;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class FrozenMineHandler extends AbstractSeasonalEvent {
    public FrozenMineHandler(EventMinePlugin plugin) {
        super(plugin, "frozen_mine", "events.frozen_mine");
    }

    @Override
    protected void buildStructure(Location origin) {
        int width = Math.max(3, plugin.getConfig().getInt(configPath + ".size.width", 9));
        int height = Math.max(2, plugin.getConfig().getInt(configPath + ".size.height", 4));
        int depth = Math.max(3, plugin.getConfig().getInt(configPath + ".size.depth", 9));
        int halfWidth = width / 2;
        int halfDepth = depth / 2;
        for (int x = -halfWidth; x <= halfWidth; x++) {
            for (int z = -halfDepth; z <= halfDepth; z++) {
                int blockX = origin.getBlockX() + x;
                int blockZ = origin.getBlockZ() + z;
                int groundY = SpawnLocationValidator.getGroundY(origin.getWorld(), blockX, blockZ);
                for (int supportY = origin.getBlockY() - 1; supportY > groundY; supportY--) {
                    placeEventBlock(new Location(origin.getWorld(), blockX, supportY, blockZ), Material.PACKED_ICE);
                }
                for (int y = 0; y < height; y++) {
                    Material material = chooseMineMaterial();
                    placeEventBlock(origin.clone().add(x, y, z), material);
                }
            }
        }
    }

    private Material chooseMineMaterial() {
        Map<String, Double> weights = new HashMap<>();
        org.bukkit.configuration.ConfigurationSection section = plugin.getConfig().getConfigurationSection(configPath + ".materials");
        if (section != null) {
            for (String key : section.getKeys(false)) weights.put(key, Math.max(0.0, section.getDouble(key)));
        }
        if (weights.isEmpty()) {
            weights.put("ICE", 35.0);
            weights.put("PACKED_ICE", 35.0);
            weights.put("BLUE_ICE", 10.0);
            weights.put("SNOW_BLOCK", 20.0);
        }
        double total = 0.0;
        for (double value : weights.values()) total += value;
        double selected = random.nextDouble() * Math.max(0.0001, total);
        for (Map.Entry<String, Double> entry : weights.entrySet()) {
            selected -= entry.getValue();
            if (selected <= 0.0) {
                Material material = Material.matchMaterial(entry.getKey());
                if (material != null && material.isBlock()) return material;
            }
        }
        return Material.PACKED_ICE;
    }

    @EventHandler
    public void onMineBlockBreak(BlockBreakEvent event) {
        if (!active || event.isCancelled()) return;
        Location key = blockKey(event.getBlock().getLocation());
        if (!eventBlocks.contains(key)) return;
        event.setCancelled(true);
        event.setDropItems(false);
        Block block = event.getBlock();
        block.setType(Material.AIR, false);
        eventBlocks.remove(key);
        dropMiningLoot(event.getPlayer(), key);
        playConfiguredSound("block-break-sound", "BLOCK_SNOW_BREAK", key);
        if (eventBlocks.isEmpty()) finish(true, event.getPlayer(), false);
    }

    @EventHandler
    public void onMineBlockPlace(BlockPlaceEvent event) {
        if (!active || center == null || event.isCancelled()) return;
        double radius = Math.max(3.0, plugin.getConfig().getDouble(configPath + ".protection.radius", 12.0));
        if (event.getBlock().getLocation().distanceSquared(center) <= radius * radius) event.setCancelled(true);
    }

    private void dropMiningLoot(Player player, Location location) {
        for (ItemStack item : plugin.getRewardManager("frozen_mine").rollLoot()) {
            giveOrDrop(player, location, item);
        }
    }

    private void giveOrDrop(Player player, Location location, ItemStack item) {
        Map<Integer, ItemStack> leftover = player.getInventory().addItem(item);
        for (ItemStack stack : leftover.values()) location.getWorld().dropItemNaturally(location.clone().add(0.5, 0.5, 0.5), stack);
    }

    @Override
    protected void onTimeExpired() {
        plugin.getMessages().broadcast("frozen-mine-expired");
        finish(false, null, false);
    }

    @Override
    protected void onFinished(boolean success, Player player) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("player", player == null ? "-" : player.getName());
        plugin.getMessages().broadcast(success ? "frozen-mine-completed" : "frozen-mine-closed", placeholders);
        plugin.getMessages().broadcast("seasonal-cleanup-start");
    }

    @Override
    protected String getBossBarTitle() {
        return plugin.getMessages().colorize(plugin.getConfig().getString(configPath + ".bossbar.title", "&b&lFROZEN MINE &7| &f%time%")
                .replace("%time%", formatTime(timeLeft)));
    }

    private String formatTime(long seconds) {
        long safe = Math.max(0L, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", safe / 60L, safe % 60L);
    }

    @Override
    public void manualCreate(CommandSender sender) {
        super.manualCreate(sender);
    }
}
