package ru.stepanyaa.eventmine;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

public final class RewardInventoryHolder implements InventoryHolder {
    private final String type;
    private Inventory inventory;

    public RewardInventoryHolder(String type) { this.type = type; }
    public String getType() { return type; }
    public void setInventory(Inventory inventory) { this.inventory = inventory; }
    public Inventory getInventory() { return inventory; }
}
