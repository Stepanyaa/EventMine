package ru.stepanyaa.eventmine;

import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import ru.stepanyaa.eventmine.season.Season;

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
        if (subcommand.equals("season")) {
            handleSeason(sender, args);
            return true;
        }
        if (subcommand.equals("rewards") || subcommand.equals("chances")) {
            if (!(sender instanceof Player)) {
                plugin.getMessages().send(sender, "player-only");
                return true;
            }
            if (!plugin.hasAdminPermission(sender)) {
                plugin.getMessages().send(sender, "no-permission");
                return true;
            }
            RewardManager.openEventSelector(plugin, (Player) sender, subcommand);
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
        if (subcommand.equals("spawn")) {
            if (!plugin.hasAdminPermission(sender)) {
                plugin.getMessages().send(sender, "no-permission");
                return true;
            }
            handleSpawnCommand(sender, args);
            return true;
        }

        plugin.getMessages().send(sender, "spawn-usage");
        return true;
    }

    private void handleSpawnCommand(CommandSender sender, String[] args) {
        if (args.length == 1) {
            plugin.getMessages().send(sender, "available-events");
            return;
        }

        String eventId;
        String action;
        if (args.length == 3) {
            eventId = args[1];
            action = args[2];
        } else if (args.length == 4 && "airdrop".equalsIgnoreCase(args[1])
                && "winter".equalsIgnoreCase(args[2])) {
            eventId = "winter-airdrop";
            action = args[3];
        } else {
            plugin.getMessages().send(sender, "spawn-usage");
            return;
        }

        handleSpawnAction(sender, eventId, action);
    }

    private void handleSpawnAction(CommandSender sender, String requestedId, String requestedAction) {
        String id = normalizeEventId(requestedId);
        String action = requestedAction.toLowerCase();

        if (!action.equals("create") && !action.equals("tp") && !action.equals("remove")) {
            plugin.getMessages().send(sender, "unknown-action");
            return;
        }

        if (action.equals("create")) {
            spawnSpecificEvent(sender, id);
            return;
        }

        switch (id) {
            case "obsidian":
                if (action.equals("remove")) obsidian.manualRemove(sender);
                else teleport(sender, obsidian::teleportPlayer);
                return;
            case "treasure":
                if (action.equals("remove")) treasure.manualRemove(sender);
                else teleport(sender, treasure::teleportPlayer);
                return;
            case "airdrop":
            case "winter_airdrop":
                if (action.equals("remove")) airDrop.manualRemove(sender);
                else teleport(sender, airDrop::teleportPlayer);
                return;
            case "frozen_mine":
                if (action.equals("remove")) plugin.getFrozenMineHandler().manualRemove(sender);
                else teleport(sender, plugin.getFrozenMineHandler()::teleportPlayer);
                return;
            case "ice_vault":
                if (action.equals("remove")) plugin.getIceVaultHandler().manualRemove(sender);
                else teleport(sender, plugin.getIceVaultHandler()::teleportPlayer);
                return;
            default:
                plugin.getMessages().send(sender, "unknown-event");
        }
    }

    private String normalizeEventId(String requestedId) {
        String id = requestedId.toLowerCase().replace('-', '_');
        if (id.equals("obsidian_mine")) return "obsidian";
        if (id.equals("treasure_hunt") || id.equals("treasure_vault")) return "treasure";
        if (id.equals("frozenmine")) return "frozen_mine";
        if (id.equals("icevault")) return "ice_vault";
        if (id.equals("winterairdrop") || id.equals("winter_airdrop") || id.equals("airdrop_winter")) {
            return "winter_airdrop";
        }
        return id;
    }

    private void teleport(CommandSender sender, java.util.function.Consumer<Player> teleportAction) {
        if (!(sender instanceof Player)) {
            plugin.getMessages().send(sender, "player-only");
            return;
        }
        teleportAction.accept((Player) sender);
    }

    private void spawnSpecificEvent(CommandSender sender, String requestedId) {
        String id = normalizeEventId(requestedId);
        if (id.equals("winter_airdrop")) {
            if (!airDrop.isEnabled()) {
                plugin.getMessages().send(sender, "event-disabled");
                return;
            }
            if (airDrop.isBusy()) {
                plugin.getMessages().send(sender, "event-already-active");
                return;
            }
            airDrop.manualCreateWinter(sender);
            return;
        }

        ru.stepanyaa.eventmine.eventapi.EventMineEvent event = plugin.getEventRegistry().get(id);
        if (event == null) {
            plugin.getMessages().send(sender, "unknown-event");
            return;
        }
        if (!event.isEnabled()) {
            plugin.getMessages().send(sender, "event-disabled");
            return;
        }
        if (event.isBusy()) {
            plugin.getMessages().send(sender, "event-already-active");
            return;
        }
        switch (id) {
            case "obsidian": obsidian.manualCreate(sender); break;
            case "treasure": treasure.manualCreate(sender); break;
            case "airdrop": airDrop.manualCreate(sender); break;
            case "frozen_mine": plugin.getFrozenMineHandler().manualCreate(sender); break;
            case "ice_vault": plugin.getIceVaultHandler().manualCreate(sender); break;
            default: plugin.getMessages().send(sender, "unknown-event"); break;
        }
    }

    private void handleSeason(CommandSender sender, String[] args) {
        if (args.length == 1) {
            Map<String, String> placeholders = new HashMap<>();
            placeholders.put("season", plugin.getSeasonManager().getSeasonName());
            placeholders.put("season_id", plugin.getSeasonManager().getCurrentSeason().getId());
            placeholders.put("mode", plugin.getSeasonManager().getMode());
            placeholders.put("next_event", plugin.getSeasonManager().getUpcomingEventName());
            placeholders.put("time", formatTime(plugin.getSeasonManager().getSecondsUntilNextEvent()));
            plugin.getMessages().send(sender, "season-status", placeholders);
            return;
        }
        if (!plugin.hasAdminPermission(sender)) {
            plugin.getMessages().send(sender, "no-permission");
            return;
        }
        if (args.length >= 2 && args[1].equalsIgnoreCase("auto")) {
            plugin.getSeasonManager().setAutomaticMode();
            plugin.getMessages().send(sender, "season-auto-enabled");
            return;
        }
        if (args.length >= 3 && args[1].equalsIgnoreCase("set")) {
            Season season = Season.fromId(args[2]);
            if (season == null) {
                plugin.getMessages().send(sender, "season-invalid");
                return;
            }
            plugin.getSeasonManager().setManualSeason(season);
            Map<String, String> placeholders = new HashMap<>();
            placeholders.put("season", plugin.getSeasonManager().getSeasonName());
            plugin.getMessages().send(sender, "season-set", placeholders);
            return;
        }
        plugin.getMessages().send(sender, "unknown-action");
    }

    private void showStatus(CommandSender sender) {
        String obsidianName = plugin.getConfig().getString("events.obsidian_mine.name", "Obsidian Mine");
        String treasureName = plugin.getConfig().getString("events.treasure_hunt.name", "Treasure Vault");
        String activeType = null;
        Location location = null;

        if (plugin.getFrozenMineHandler().isActive()) {
            activeType = "frozen_mine";
            location = plugin.getFrozenMineHandler().getCenterLocation();
        } else if (plugin.getIceVaultHandler().isActive()) {
            activeType = "ice_vault";
            location = plugin.getIceVaultHandler().getCenterLocation();
        } else if (airDrop.isActive()) {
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
                    : "frozen_mine".equals(activeType) ? plugin.getFrozenMineHandler().getDisplayName()
                    : "ice_vault".equals(activeType) ? plugin.getIceVaultHandler().getDisplayName()
                    : plugin.getConfig().getString("events.airdrop.name", "Air Drop");
            placeholders.put("event", activeName);
            placeholders.put("x", String.valueOf(location.getBlockX()));
            placeholders.put("y", String.valueOf(location.getBlockY()));
            placeholders.put("z", String.valueOf(location.getBlockZ()));
            sender.sendMessage(plugin.getMessages().get("status-active", sender, placeholders));
        }

        String nextName;
        long nextSeconds;
        if (plugin.getSeasonManager().isSchedulerEnabled()) {
            nextName = plugin.getSeasonManager().getUpcomingEventName();
            nextSeconds = plugin.getSeasonManager().getSecondsUntilNextEvent();
        } else if ("airdrop".equals(activeType)) {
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
        if (!plugin.hasAdminPermission(sender)) return Collections.emptyList();

        if (args.length == 1) {
            return Arrays.asList("season", "chances", "rewards", "reload", "spawn");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("spawn")) {
            return Arrays.asList("obsidian", "treasure", "airdrop", "frozen_mine", "ice_vault");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("spawn")) {
            if (args[1].equalsIgnoreCase("airdrop")) {
                return Arrays.asList("create", "tp", "remove", "winter");
            }
            return Arrays.asList("create", "tp", "remove");
        }
        if (args.length == 4 && args[0].equalsIgnoreCase("spawn")
                && args[1].equalsIgnoreCase("airdrop") && args[2].equalsIgnoreCase("winter")) {
            return Arrays.asList("create", "tp", "remove");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("season")) {
            return Arrays.asList("set", "auto");
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("season")
                && args[1].equalsIgnoreCase("set")) {
            return Arrays.asList("winter", "spring", "summer", "autumn");
        }
        return Collections.emptyList();
    }

}
