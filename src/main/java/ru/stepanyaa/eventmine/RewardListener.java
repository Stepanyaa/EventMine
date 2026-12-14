package ru.stepanyaa.eventmine;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.Map;

public class RewardListener implements Listener {
    private final EventMinePlugin plugin;

    public RewardListener(EventMinePlugin plugin) { this.plugin = plugin; }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        Inventory inventory = event.getInventory();
        if (!(inventory.getHolder() instanceof RewardInventoryHolder)) return;
        RewardInventoryHolder holder = (RewardInventoryHolder) inventory.getHolder();
        if (holder.getType().startsWith("storage:")) {
            String eventId = holder.getType().substring("storage:".length());
            plugin.getRewardManager(eventId).updateRewardsFromInventory(inventory.getContents());
            plugin.getMessages().send(event.getPlayer(), "rewards-updated");
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof RewardInventoryHolder)) return;
        String type = ((RewardInventoryHolder) top.getHolder()).getType();
        if (!type.startsWith("storage:")) event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof RewardInventoryHolder)) return;
        RewardInventoryHolder holder = (RewardInventoryHolder) top.getHolder();
        String type = holder.getType();
        if (type.startsWith("storage:")) return;
        event.setCancelled(true);
        if (event.getClickedInventory() != top || !(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        if (type.startsWith("selector:")) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType() == Material.AIR) return;
            String eventId;
            if (clicked.getType() == Material.OBSIDIAN) eventId = "obsidian";
            else if (clicked.getType() == Material.CHEST) eventId = "treasure";
            else if (clicked.getType() == Material.CHEST_MINECART) eventId = "airdrop";
            else if (clicked.getType() == Material.PACKED_ICE) eventId = "frozen_mine";
            else if (clicked.getType() == Material.BLUE_ICE) eventId = "ice_vault";
            else return;
            String mode = type.substring("selector:".length());
            if ("rewards".equals(mode)) plugin.getRewardManager(eventId).openStorage(player);
            else plugin.getRewardManager(eventId).openSettings(player);
            return;
        }
        if (!type.startsWith("settings:")) return;
        String eventId = type.substring("settings:".length());
        RewardManager manager = plugin.getRewardManager(eventId);
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType() == Material.AIR) return;
        ItemStack clickedCopy = withoutLore(clicked);
        ItemStack realKey = null;
        for (Map.Entry<ItemStack, RewardManager.RewardData> entry : manager.getRewards().entrySet()) {
            if (entry.getKey().isSimilar(clickedCopy)) {
                realKey = entry.getKey();
                break;
            }
        }
        if (realKey != null) {
            manager.changeChance(realKey, event.isLeftClick(), event.isShiftClick());
            manager.drawSettings(top);
        }
    }

    private ItemStack withoutLore(ItemStack source) {
        ItemStack copy = source.clone();
        ItemMeta meta = copy.getItemMeta();
        if (meta != null) {
            meta.setLore(null);
            copy.setItemMeta(meta);
        }
        return copy;
    }
}
