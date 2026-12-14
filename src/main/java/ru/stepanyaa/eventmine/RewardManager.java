package ru.stepanyaa.eventmine;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import ru.stepanyaa.eventmine.platform.PlatformBridge;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public class RewardManager {
    private final EventMinePlugin plugin;
    private final String eventId;
    private final Map<ItemStack, RewardData> rewards = new LinkedHashMap<>();
    private final File file;

    public static class RewardData {
        public int chance;
        public int min;
        public int max;

        public RewardData(int chance, int min, int max) {
            this.chance = Math.max(0, Math.min(100, chance));
            this.min = Math.max(1, min);
            this.max = Math.max(this.min, max);
        }
    }

    public RewardManager(EventMinePlugin plugin, String eventId) {
        this.plugin = plugin;
        this.eventId = eventId;
        File folder = new File(plugin.getDataFolder(), "rewards");
        if (!folder.exists() && !folder.mkdirs()) {
            plugin.getLogger().warning("Could not create rewards directory: " + folder.getAbsolutePath());
        }
        this.file = new File(folder, eventId + ".yml");
        load();
    }

    public String getEventId() { return eventId; }

    public synchronized void updateRewardsFromInventory(ItemStack[] contents) {
        Map<ItemStack, RewardData> updated = new LinkedHashMap<>();
        for (ItemStack item : contents) {
            if (item == null || item.getType() == Material.AIR) continue;
            ItemStack single = item.clone();
            single.setAmount(1);
            RewardData data = new RewardData(50, 1, 1);
            for (Map.Entry<ItemStack, RewardData> entry : rewards.entrySet()) {
                if (entry.getKey().isSimilar(single)) {
                    RewardData old = entry.getValue();
                    data = new RewardData(old.chance, old.min, old.max);
                    break;
                }
            }
            updated.put(single, data);
        }
        rewards.clear();
        rewards.putAll(updated);
        save();
    }

    public synchronized void changeChance(ItemStack key, boolean isLeft, boolean isShift) {
        RewardData data = findData(key);
        if (data == null) return;
        int difference = isShift ? 10 : 1;
        if (!isLeft) difference = -difference;
        data.chance = Math.max(0, Math.min(100, data.chance + difference));
        save();
    }

    private RewardData findData(ItemStack key) {
        for (Map.Entry<ItemStack, RewardData> entry : rewards.entrySet()) {
            if (entry.getKey().isSimilar(key)) return entry.getValue();
        }
        return null;
    }

    public synchronized void openSettings(Player player) {
        String title = plugin.getMessages().get("gui.settings-title", player);
        RewardInventoryHolder holder = new RewardInventoryHolder("settings:" + eventId);
        Inventory inventory = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inventory);
        drawSettings(inventory, player);
        player.openInventory(inventory);
    }

    public synchronized void drawSettings(Inventory inventory) {
        Player viewer = inventory.getViewers().isEmpty() ? null : inventory.getViewers().get(0) instanceof Player
                ? (Player) inventory.getViewers().get(0) : null;
        drawSettings(inventory, viewer);
    }

    private synchronized void drawSettings(Inventory inventory, Player viewer) {
        inventory.clear();
        int slot = 0;
        for (Map.Entry<ItemStack, RewardData> entry : rewards.entrySet()) {
            if (slot >= inventory.getSize()) break;
            ItemStack icon = entry.getKey().clone();
            ItemMeta meta = icon.getItemMeta();
            if (meta == null) continue;
            RewardData data = entry.getValue();
            List<String> lore = new ArrayList<>();
            lore.add("§8--------------------");
            lore.add(plugin.getMessages().get("gui.chance", viewer, placeholders(data)));
            lore.add(plugin.getMessages().get("gui.minimum", viewer, placeholders(data)));
            lore.add(plugin.getMessages().get("gui.maximum", viewer, placeholders(data)));
            lore.add("");
            lore.add(plugin.getMessages().get("gui.left-click", viewer));
            lore.add(plugin.getMessages().get("gui.right-click", viewer));
            lore.add(plugin.getMessages().get("gui.shift-click", viewer));
            lore.add("§8--------------------");
            meta.setLore(lore);
            icon.setItemMeta(meta);
            inventory.setItem(slot++, icon);
        }
    }

    private Map<String, String> placeholders(RewardData data) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("chance", String.valueOf(data.chance));
        values.put("min", String.valueOf(data.min));
        values.put("max", String.valueOf(data.max));
        return values;
    }

    public synchronized List<ItemStack> rollLoot() {
        List<ItemStack> loot = new ArrayList<>();
        for (Map.Entry<ItemStack, RewardData> entry : rewards.entrySet()) {
            RewardData data = entry.getValue();
            if (ThreadLocalRandom.current().nextDouble() * 100.0 < data.chance) {
                int amount = data.min + ThreadLocalRandom.current().nextInt(data.max - data.min + 1);
                ItemStack item = entry.getKey().clone();
                int maxStack = Math.max(1, item.getMaxStackSize());
                while (amount > 0) {
                    int stackAmount = Math.min(maxStack, amount);
                    ItemStack stack = item.clone();
                    stack.setAmount(stackAmount);
                    loot.add(stack);
                    amount -= stackAmount;
                }
            }
        }
        return loot;
    }

    public synchronized List<ItemStack> rollLootGuaranteed() {
        List<ItemStack> loot = rollLoot();
        if (!loot.isEmpty()) return loot;
        if (rewards.isEmpty()) {
            addDefaultRewards();
            save();
        }
        if (rewards.isEmpty()) return loot;
        List<Map.Entry<ItemStack, RewardData>> entries = new ArrayList<>(rewards.entrySet());
        Map.Entry<ItemStack, RewardData> selected = entries.get(ThreadLocalRandom.current().nextInt(entries.size()));
        int amount = Math.max(1, selected.getValue().min);
        ItemStack template = selected.getKey();
        int maxStack = Math.max(1, template.getMaxStackSize());
        while (amount > 0) {
            int stackAmount = Math.min(maxStack, amount);
            ItemStack stack = template.clone();
            stack.setAmount(stackAmount);
            loot.add(stack);
            amount -= stackAmount;
        }
        return loot;
    }

    public synchronized void save() {
        FileConfiguration config = new YamlConfiguration();
        int index = 0;
        for (Map.Entry<ItemStack, RewardData> entry : rewards.entrySet()) {
            String path = "items." + index++;
            config.set(path + ".item", entry.getKey());
            config.set(path + ".chance", entry.getValue().chance);
            config.set(path + ".min", entry.getValue().min);
            config.set(path + ".max", entry.getValue().max);
        }
        try {
            config.save(file);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save " + file.getName() + ": " + exception.getMessage());
        }
    }

    public synchronized void reload() { load(); }

    private synchronized void load() {
        rewards.clear();
        if (!file.exists()) {
            if ("treasure".equals(eventId)) {
                File legacy = new File(plugin.getDataFolder(), "rewards.yml");
                if (legacy.isFile()) {
                    read(YamlConfiguration.loadConfiguration(legacy));
                    if (rewards.isEmpty()) addDefaultRewards();
                    save();
                    return;
                }
            }
            addDefaultRewards();
            save();
            return;
        }
        read(YamlConfiguration.loadConfiguration(file));
        if (rewards.isEmpty()) {
            addDefaultRewards();
            save();
            plugin.getLogger().warning("Reward file " + file.getName() + " was empty. EventMine default rewards have been restored.");
            return;
        }
        if (migrateUnchangedSeasonalDefaults()) {
            save();
            plugin.getLogger().info("Updated unchanged default seasonal rewards in " + file.getName() + ". Custom reward files are preserved.");
        }
    }

    private boolean migrateUnchangedSeasonalDefaults() {
        if ("frozen_mine".equals(eventId)) {
            return matchesExactRewards(new Material[]{Material.SNOWBALL, Material.GUNPOWDER, Material.IRON_INGOT,
                            Material.GOLD_INGOT, Material.DIAMOND, Material.EMERALD, Material.PRISMARINE_CRYSTALS},
                    new int[][]{{58, 2, 5}, {22, 1, 3}, {14, 1, 2}, {8, 1, 2}, {3, 1, 1}, {2, 1, 1}, {5, 1, 1}})
                    || matchesExactRewards(new Material[]{Material.SNOWBALL, Material.GUNPOWDER, Material.IRON_INGOT,
                            Material.GOLD_INGOT, Material.DIAMOND, Material.EMERALD, Material.PRISMARINE_CRYSTALS},
                    new int[][]{{100, 2, 5}, {32, 1, 3}, {35, 2, 4}, {20, 1, 3}, {7, 1, 2}, {4, 1, 1}, {10, 1, 2}});
        }
        if ("ice_vault".equals(eventId)) {
            Material[] materials = new Material[]{Material.DIAMOND, Material.EMERALD, Material.GOLD_INGOT,
                    Material.IRON_INGOT, Material.NETHERITE_SCRAP, Material.ENCHANTED_BOOK,
                    Material.GOLDEN_APPLE, Material.EXPERIENCE_BOTTLE, Material.SHULKER_SHELL};
            return matchesExactRewards(materials,
                    new int[][]{{95, 10, 16}, {100, 16, 24}, {90, 24, 40}, {90, 32, 48}, {35, 1, 2},
                            {30, 1, 1}, {25, 1, 2}, {80, 24, 40}, {12, 1, 1}})
                    || matchesExactRewards(materials,
                    new int[][]{{95, 20, 28}, {100, 30, 45}, {95, 120, 180}, {95, 220, 320}, {40, 2, 4},
                            {35, 1, 1}, {30, 2, 4}, {90, 48, 96}, {18, 1, 2}});
        }
        return false;
    }

    private boolean matchesExactRewards(Material[] materials, int[][] values) {
        if (rewards.size() != materials.length || materials.length != values.length) return false;
        boolean[] found = new boolean[materials.length];
        for (Map.Entry<ItemStack, RewardData> entry : rewards.entrySet()) {
            ItemStack item = entry.getKey();
            if (item == null || !item.isSimilar(new ItemStack(item.getType()))) return false;
            int index = -1;
            for (int i = 0; i < materials.length; i++) {
                if (materials[i] == item.getType()) {
                    index = i;
                    break;
                }
            }
            if (index < 0 || found[index]) return false;
            RewardData data = entry.getValue();
            if (data.chance != values[index][0] || data.min != values[index][1] || data.max != values[index][2]) return false;
            found[index] = true;
        }
        for (boolean value : found) if (!value) return false;
        rewards.clear();
        addDefaultRewards();
        return true;
    }

    private void addDefaultRewards() {
        if ("obsidian".equals(eventId)) {
            addDefault(Material.DIAMOND, 12, 1, 2);
            addDefault(Material.GOLD_INGOT, 35, 2, 5);
            addDefault(Material.IRON_INGOT, 55, 3, 8);
        } else if ("airdrop".equals(eventId)) {
            addDefault(Material.DIAMOND, 70, 2, 5);
            addDefault(Material.EMERALD, 65, 3, 8);
            addDefault(Material.GOLDEN_APPLE, 25, 1, 2);
            addDefault(Material.NETHERITE_SCRAP, 15, 1, 3);
            addDefault(Material.EXPERIENCE_BOTTLE, 80, 8, 24);
        } else if ("frozen_mine".equals(eventId)) {
            addDefault(Material.SNOWBALL, 30, 1, 2);
            addDefault(Material.GUNPOWDER, 1, 1, 1);
            addDefault(Material.IRON_INGOT, 1, 1, 1);
            addDefault(Material.GOLD_NUGGET, 2, 1, 2);
            addDefault(Material.LAPIS_LAZULI, 2, 1, 2);
            addDefault(Material.COAL, 3, 1, 2);
            addDefault(Material.PRISMARINE_CRYSTALS, 1, 1, 1);
        } else if ("ice_vault".equals(eventId)) {
            addDefault(Material.DIAMOND, 40, 1, 2);
            addDefault(Material.EMERALD, 35, 1, 2);
            addDefault(Material.GOLD_INGOT, 35, 2, 4);
            addDefault(Material.IRON_INGOT, 30, 3, 5);
            addDefault(Material.NETHERITE_SCRAP, 5, 1, 1);
            addDefault(Material.ENCHANTED_BOOK, 10, 1, 1);
            addDefault(Material.GOLDEN_APPLE, 8, 1, 1);
            addDefault(Material.EXPERIENCE_BOTTLE, 20, 2, 5);
            addDefault(Material.SHULKER_SHELL, 3, 1, 1);
            addDefault(Material.PRISMARINE_CRYSTALS, 18, 1, 3);
            addDefault(Material.NAUTILUS_SHELL, 5, 1, 1);
        } else {
            addDefault(Material.DIAMOND, 35, 1, 3);
            addDefault(Material.EMERALD, 35, 2, 5);
            addDefault(Material.GOLD_INGOT, 60, 4, 10);
            addDefault(Material.IRON_INGOT, 70, 5, 12);
        }
    }

    private void addDefault(Material material, int chance, int min, int max) {
        rewards.put(new ItemStack(material), new RewardData(chance, min, max));
    }

    private void read(FileConfiguration config) {
        if (!config.isConfigurationSection("items")) return;
        for (String key : config.getConfigurationSection("items").getKeys(false)) {
            ItemStack item = config.getItemStack("items." + key + ".item");
            if (item == null || item.getType() == Material.AIR) continue;
            int chance = config.getInt("items." + key + ".chance", 50);
            int min = config.getInt("items." + key + ".min", 1);
            int max = config.getInt("items." + key + ".max", min);
            item.setAmount(1);
            rewards.put(item, new RewardData(chance, min, max));
        }
    }

    public synchronized Map<ItemStack, RewardData> getRewards() { return new LinkedHashMap<>(rewards); }

    public synchronized void openStorage(Player player) {
        String title = plugin.getMessages().get("gui.storage-title", player);
        RewardInventoryHolder holder = new RewardInventoryHolder("storage:" + eventId);
        Inventory inventory = Bukkit.createInventory(holder, 54, title);
        holder.setInventory(inventory);
        int slot = 0;
        for (ItemStack item : rewards.keySet()) {
            if (slot >= inventory.getSize()) break;
            inventory.setItem(slot++, item.clone());
        }
        player.openInventory(inventory);
    }

    public static void openEventSelector(EventMinePlugin plugin, Player player, String mode) {
        String title = plugin.getMessages().get("gui.event-selector-title", player);
        RewardInventoryHolder holder = new RewardInventoryHolder("selector:" + mode);
        Inventory inventory = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inventory);
        addSelectorItem(plugin, inventory, 10, Material.OBSIDIAN, plugin.getMessages().get("gui.obsidian-event", player));
        addSelectorItem(plugin, inventory, 11, Material.CHEST, plugin.getMessages().get("gui.treasure-event", player));
        addSelectorItem(plugin, inventory, 13, Material.CHEST_MINECART, plugin.getMessages().get("gui.airdrop-event", player));
        addSelectorItem(plugin, inventory, 15, Material.PACKED_ICE, plugin.getMessages().get("gui.frozen-mine-event", player));
        addSelectorItem(plugin, inventory, 16, Material.BLUE_ICE, plugin.getMessages().get("gui.ice-vault-event", player));
        player.openInventory(inventory);
    }

    private static void addSelectorItem(EventMinePlugin plugin, Inventory inventory, int slot, Material material, String name) {
        ItemStack icon = new ItemStack(material);
        ItemMeta meta = icon.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(plugin.getMessages().colorize("&6" + name));
            List<String> lore = new ArrayList<>();
            lore.add(plugin.getMessages().colorize("&7Click to edit this event"));
            meta.setLore(lore);
            icon.setItemMeta(meta);
        }
        inventory.setItem(slot, icon);
    }
}
