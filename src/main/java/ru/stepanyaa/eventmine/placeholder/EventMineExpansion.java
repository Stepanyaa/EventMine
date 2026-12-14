package ru.stepanyaa.eventmine.placeholder;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import ru.stepanyaa.eventmine.EventMinePlugin;

import java.util.Locale;

public final class EventMineExpansion extends PlaceholderExpansion {
    private final EventMinePlugin plugin;

    public EventMineExpansion(EventMinePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() { return "eventmine"; }

    @Override
    public String getAuthor() { return "Stepanyaa"; }

    @Override
    public String getVersion() { return "3.0.0"; }

    @Override
    public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null) return "";
        switch (params.toLowerCase(Locale.ROOT)) {
            case "active_event":
                if (plugin.getFrozenMineHandler().isActive()) return "frozen_mine";
                if (plugin.getIceVaultHandler().isActive()) return "ice_vault";
                if (plugin.getAirDropHandler().isActive()) return "airdrop";
                if (plugin.getObsidianHandler().isActive()) return "obsidian";
                if (plugin.getTreasureHandler().isActive()) return "treasure";
                return "none";
            case "active_event_name":
                if (plugin.getFrozenMineHandler().isActive()) return plugin.getFrozenMineHandler().getDisplayName();
                if (plugin.getIceVaultHandler().isActive()) return plugin.getIceVaultHandler().getDisplayName();
                if (plugin.getAirDropHandler().isActive()) return plugin.getConfig().getString("events.airdrop.name", "Air Drop");
                if (plugin.getObsidianHandler().isActive()) return plugin.getConfig().getString("events.obsidian_mine.name", "Obsidian Mine");
                if (plugin.getTreasureHandler().isActive()) return plugin.getConfig().getString("events.treasure_hunt.name", "Treasure Vault");
                return "";
            case "obsidian_active": return String.valueOf(plugin.getObsidianHandler().isActive());
            case "treasure_active": return String.valueOf(plugin.getTreasureHandler().isActive());
            case "airdrop_active": return String.valueOf(plugin.getAirDropHandler().isActive());
            case "frozen_mine_active": return String.valueOf(plugin.getFrozenMineHandler().isActive());
            case "ice_vault_active": return String.valueOf(plugin.getIceVaultHandler().isActive());
            case "season": return plugin.getSeasonManager().getCurrentSeason().getId();
            case "season_name": return plugin.getSeasonManager().getSeasonName();
            case "next_event": return plugin.getSeasonManager().getUpcomingEventName();
            case "next_event_time": return String.valueOf(plugin.getSeasonManager().getSecondsUntilNextEvent());
            case "obsidian_time": return String.valueOf(plugin.getObsidianHandler().getRemainingDuration());
            case "treasure_time": return String.valueOf(plugin.getTreasureHandler().getRemainingDuration());
            case "airdrop_time": return String.valueOf(plugin.getAirDropHandler().getEventTimeLeft());
            case "frozen_mine_time": return String.valueOf(plugin.getFrozenMineHandler().getRemainingTime());
            case "ice_vault_time": return String.valueOf(plugin.getIceVaultHandler().getRemainingTime());
            case "airdrop_capture_progress": return String.valueOf(plugin.getAirDropHandler().getCaptureProgress());
            case "airdrop_capture_duration": return String.valueOf(plugin.getAirDropHandler().getCaptureDuration());
            case "airdrop_respawn": return String.valueOf(plugin.getAirDropHandler().getRespawnTimeLeft());
            default: return null;
        }
    }
}
