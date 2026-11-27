package ru.stepanyaa.eventmine;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class EventMineCommand implements CommandExecutor, TabCompleter {
    private final EventMinePlugin plugin;
    private final ObsidianMineHandler obsidian;
    private final TreasureHuntHandler treasure;
    private final ru.stepanyaa.eventmine.events.AirDropHandler airDrop;

    public EventMineCommand(EventMinePlugin plugin, ObsidianMineHandler obsidian, TreasureHuntHandler treasure,
                            ru.stepanyaa.eventmine.events.AirDropHandler airDrop) {
        this.plugin = plugin;
        this.obsidian = obsidian;
        this.treasure = treasure;
        this.airDrop = airDrop;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            showStatus(sender);
            return true;
        }

        String subcommand = args[0].toLowerCase();
        if (subcommand.equals("rewards") || subcommand.equals("chances")) {
            if (!(sender instanceof Player)) {
                plugin.getMessages().send(sender, "player-only");
                return true;
            }
            if (!plugin.hasAdminPermission(sender)) {
                plugin.getMessages().send(sender, "no-permission");
                return true;
            }
            Player player = (Player) sender;
            RewardManager.openEventSelector(plugin, player, subcommand);
            return true;
        }

        if (subcommand.equals("reload")) {
            if (!plugin.hasAdminPermission(sender)) {
                plugin.getMessages().send(sender, "no-permission");
                return true;
            }
            plugin.reloadPlugin();
            plugin.getMessages().send(sender, "reloaded");
            return true;
        }

        if (!plugin.hasAdminPermission(sender)) {
            plugin.getMessages().send(sender, "no-permission");
            return true;
        }

        if (args.length >= 2) {
            String action = args[1].toLowerCase();
            if (subcommand.equals("obsidian")) {
                handleObsidian(sender, action);
                return true;
            }
            if (subcommand.equals("treasure")) {
                handleTreasure(sender, action);
                return true;
            }
            if (subcommand.equals("airdrop")) {
                handleAirDrop(sender, action);
                return true;
            }
        }

        showStatus(sender);
        return true;
    }

    private void handleObsidian(CommandSender sender, String action) {
        switch (action) {
            case "create":
                obsidian.manualCreate(sender);
                break;
            case "remove":
                obsidian.manualRemove(sender);
                break;
            case "tp":
                if (sender instanceof Player) {
                    obsidian.teleportPlayer((Player) sender);
                } else {
                    plugin.getMessages().send(sender, "player-only");
                }
                break;
            default:
                plugin.getMessages().send(sender, "unknown-action");
                break;
        }
    }

    private void handleTreasure(CommandSender sender, String action) {
        switch (action) {
            case "create":
                treasure.manualCreate(sender);
                break;
            case "remove":
                treasure.manualRemove(sender);
                break;
            case "tp":
                if (sender instanceof Player) {
                    treasure.teleportPlayer((Player) sender);
                } else {
                    plugin.getMessages().send(sender, "player-only");
                }
                break;
            default:
                plugin.getMessages().send(sender, "unknown-action");
                break;
        }
    }


    private void handleAirDrop(CommandSender sender, String action) {
        switch (action) {
            case "create":
                airDrop.manualCreate(sender);
                break;
            case "remove":
                airDrop.manualRemove(sender);
                break;
            case "tp":
                if (sender instanceof Player) airDrop.teleportPlayer((Player) sender);
                else plugin.getMessages().send(sender, "player-only");
                break;
            default:
                plugin.getMessages().send(sender, "unknown-action");
                break;
        }
    }

    private void showStatus(CommandSender sender) {
        String obsidianName = plugin.getConfig().getString("events.obsidian_mine.name", "Obsidian Mine");
        String treasureName = plugin.getConfig().getString("events.treasure_hunt.name", "Treasure Vault");
        String activeType = null;
        Location location = null;

        if (airDrop.isActive()) {
            activeType = "airdrop";
            location = airDrop.getCenterLocation();
        } else if (obsidian.isActive()) {
            activeType = "obsidian";
            location = obsidian.getCenterLocation();
        } else if (treasure.isActive()) {
            activeType = "treasure";
            location = treasure.getCenterLocation();
        }

        if (activeType == null) {
            sender.sendMessage(plugin.getMessages().get("status-none", sender));
        } else {
            Map<String, String> placeholders = new HashMap<>();
            String activeName = "obsidian".equals(activeType) ? obsidianName
                    : "treasure".equals(activeType) ? treasureName
                    : plugin.getConfig().getString("events.airdrop.name", "Air Drop");
            placeholders.put("event", activeName);
            placeholders.put("x", String.valueOf(location.getBlockX()));
            placeholders.put("y", String.valueOf(location.getBlockY()));
            placeholders.put("z", String.valueOf(location.getBlockZ()));
            sender.sendMessage(plugin.getMessages().get("status-active", sender, placeholders));
        }

        String nextName;
        long nextSeconds;
        if ("airdrop".equals(activeType)) {
            nextName = obsidianName;
            nextSeconds = airDrop.getRespawnTimeLeft() + obsidian.getConfigRespawnTime();
        } else if ("obsidian".equals(activeType)) {
            nextName = treasureName;
            nextSeconds = obsidian.getRemainingDuration() + treasure.getConfigRespawnTime();
        } else if ("treasure".equals(activeType)) {
            nextName = plugin.getConfig().getString("events.airdrop.name", "Air Drop");
            nextSeconds = treasure.getRemainingDuration() + airDrop.getRespawnTimeLeft();
        } else {
            long obsidianLeft = obsidian.getRespawnTimeLeft();
            long treasureLeft = treasure.getRespawnTimeLeft();
            long airDropLeft = airDrop.getRespawnTimeLeft();
            if (obsidianLeft > 0 && (airDropLeft <= 0 || obsidianLeft <= airDropLeft)) {
                nextName = obsidianName;
                nextSeconds = obsidianLeft;
            } else if (treasureLeft > 0 && (airDropLeft <= 0 || treasureLeft <= airDropLeft)) {
                nextName = treasureName;
                nextSeconds = treasureLeft;
            } else if (airDropLeft > 0) {
                nextName = plugin.getConfig().getString("events.airdrop.name", "Air Drop");
                nextSeconds = airDropLeft;
            } else {
                nextName = plugin.getMessages().get("status-unknown", sender);
                nextSeconds = 0;
            }
        }

        Map<String, String> next = new HashMap<>();
        next.put("event", nextName);
        next.put("time", formatTime(nextSeconds));
        sender.sendMessage(plugin.getMessages().get("status-next", sender, next));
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

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!plugin.hasAdminPermission(sender)) {
            return Collections.emptyList();
        }
        if (args.length == 1) {
            return Arrays.asList("reload", "obsidian", "treasure", "airdrop", "rewards", "chances");
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("obsidian") || args[0].equalsIgnoreCase("treasure") || args[0].equalsIgnoreCase("airdrop"))) {
            return Arrays.asList("create", "remove", "tp");
        }
        return Collections.emptyList();
    }
}
