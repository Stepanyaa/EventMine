package ru.stepanyaa.eventmine.season;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import ru.stepanyaa.eventmine.EventMinePlugin;
import ru.stepanyaa.eventmine.eventapi.EventMineEvent;
import ru.stepanyaa.eventmine.platform.PlatformTask;

import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public final class SeasonManager {
    private final EventMinePlugin plugin;
    private final Random random = new Random();
    private final File file;
    private volatile YamlConfiguration config;
    private volatile PlatformTask schedulerTask;
    private volatile int secondsUntilNextEvent;
    private volatile boolean warned;
    private volatile String lastSelectedEvent = "";
    private volatile String pendingEventId = "";
    private volatile String selectionSeasonId = "";

    public SeasonManager(EventMinePlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "seasons.yml");
        reloadConfig();
    }

    public synchronized void reloadConfig() {
        new ru.stepanyaa.eventmine.DefaultFileUpdater(plugin).update("seasons.yml");
        config = YamlConfiguration.loadConfiguration(file);
        migrateSchedulerDefaults();
        if (secondsUntilNextEvent <= 0) {
            secondsUntilNextEvent = Math.max(0, config.getInt("settings.scheduler.startup-delay-seconds", 900));
        }
    }

    public synchronized void start() {
        stop();
        if (!isSchedulerEnabled()) return;
        if (secondsUntilNextEvent <= 0) {
            secondsUntilNextEvent = Math.max(0, config.getInt("settings.scheduler.startup-delay-seconds", 900));
        }
        selectionSeasonId = getCurrentSeason().getId();
        pendingEventId = selectWeightedEventId();
        schedulerTask = plugin.getPlatform().runGlobalTimer(this::tick, 20L, 20L);
        plugin.getLogger().info("Season scheduler started. Current season: " + getCurrentSeason().getId());
    }

    public synchronized void stop() {
        if (schedulerTask != null) schedulerTask.cancel();
        schedulerTask = null;
    }

    public synchronized void restart() {
        reloadConfig();
        start();
    }

    public boolean isSchedulerEnabled() {
        return config != null && config.getBoolean("settings.scheduler.enabled", true);
    }

    public Season getCurrentSeason() {
        YamlConfiguration yaml = config;
        if (yaml == null) return Season.WINTER;
        String mode = yaml.getString("settings.mode", "AUTO");
        if ("MANUAL".equalsIgnoreCase(mode)) {
            Season manual = Season.fromId(yaml.getString("settings.manual-season", "WINTER"));
            if (manual != null) return manual;
        }
        ZoneId zone;
        try {
            zone = ZoneId.of(yaml.getString("settings.timezone", "Europe/Warsaw"));
        } catch (RuntimeException exception) {
            zone = ZoneId.systemDefault();
        }
        LocalDate today = ZonedDateTime.now(zone).toLocalDate();
        for (Season season : Season.values()) {
            if (isInSeason(today, season)) return season;
        }
        return Season.WINTER;
    }

    public String getSeasonName() {
        Season season = getCurrentSeason();
        String configured = config.getString("seasons." + season.getId() + ".display-name");
        return configured == null || configured.trim().isEmpty() ? season.getDefaultName() : configured;
    }

    public int getWeight(String eventId) {
        String path = "seasons." + getCurrentSeason().getId() + ".weights." + eventId.toLowerCase(Locale.ROOT);
        return Math.max(0, config.getInt(path, 0));
    }

    public String getVisual(String key, String fallback) {
        String path = "seasons." + getCurrentSeason().getId() + ".visuals." + key;
        String value = config.getString(path, fallback);
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    public boolean isCurrentSeason(Season season) {
        return season != null && getCurrentSeason() == season;
    }

    public int getSecondsUntilNextEvent() {
        return Math.max(0, secondsUntilNextEvent);
    }

    public String getLastSelectedEvent() {
        return lastSelectedEvent;
    }

    public String getUpcomingEventName() {
        refreshSelectionForSeason();
        EventMineEvent event = plugin.getEventRegistry().get(pendingEventId);
        if (event == null || !event.isEnabled() || getWeight(event.getId()) <= 0) {
            pendingEventId = selectWeightedEventId();
            event = plugin.getEventRegistry().get(pendingEventId);
        }
        return event == null ? "-" : event.getDisplayName();
    }

    public void setManualSeason(Season season) {
        if (season == null) throw new IllegalArgumentException("Season cannot be null");
        config.set("settings.mode", "MANUAL");
        config.set("settings.manual-season", season.getId().toUpperCase(Locale.ROOT));
        save();
        secondsUntilNextEvent = Math.max(0, config.getInt("settings.scheduler.startup-delay-seconds", 900));
        selectionSeasonId = getCurrentSeason().getId();
        pendingEventId = selectWeightedEventId();
        warned = false;
    }

    public void setAutomaticMode() {
        config.set("settings.mode", "AUTO");
        save();
        secondsUntilNextEvent = Math.max(0, config.getInt("settings.scheduler.startup-delay-seconds", 900));
        selectionSeasonId = getCurrentSeason().getId();
        pendingEventId = selectWeightedEventId();
        warned = false;
    }

    public String getMode() {
        return config.getString("settings.mode", "AUTO").toUpperCase(Locale.ROOT);
    }

    private void save() {
        try {
            config.save(file);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save seasons.yml: " + exception.getMessage());
        }
    }

    private void migrateSchedulerDefaults() {
        boolean updated = false;
        if (config.getInt("settings.scheduler.startup-delay-seconds", 900) == 120) {
            config.set("settings.scheduler.startup-delay-seconds", 900);
            updated = true;
        }
        if (config.getInt("settings.scheduler.minimum-delay-seconds", 3600) == 1800) {
            config.set("settings.scheduler.minimum-delay-seconds", 3600);
            updated = true;
        }
        if (config.getInt("settings.scheduler.maximum-delay-seconds", 7200) == 3600) {
            config.set("settings.scheduler.maximum-delay-seconds", 7200);
            updated = true;
        }
        if (updated) {
            plugin.getLogger().info("Updated legacy default event timing: first event in 15 minutes, following events every 1-2 hours.");
        }
        if (config.getInt("settings.config-version", 0) < 2) config.set("settings.config-version", 2);
        save();
    }

    private boolean isInSeason(LocalDate date, Season season) {
        String base = "seasons." + season.getId() + ".";
        MonthDay start = parseMonthDay(config.getString(base + "start"));
        MonthDay end = parseMonthDay(config.getString(base + "end"));
        if (start == null || end == null) return defaultSeason(date) == season;
        MonthDay current = MonthDay.from(date);
        if (start.equals(end)) return true;
        if (start.compareTo(end) < 0) {
            return current.compareTo(start) >= 0 && current.compareTo(end) < 0;
        }
        return current.compareTo(start) >= 0 || current.compareTo(end) < 0;
    }

    private MonthDay parseMonthDay(String value) {
        if (value == null || value.trim().isEmpty()) return null;
        try {
            return MonthDay.parse("--" + value.trim());
        } catch (DateTimeParseException exception) {
            plugin.getLogger().warning("Invalid season date in seasons.yml: " + value);
            return null;
        }
    }

    private Season defaultSeason(LocalDate date) {
        int month = date.getMonthValue();
        if (month == 12 || month <= 2) return Season.WINTER;
        if (month <= 5) return Season.SPRING;
        if (month <= 8) return Season.SUMMER;
        return Season.AUTUMN;
    }

    private void tick() {
        if (!isSchedulerEnabled()) return;
        refreshSelectionForSeason();
        if (Bukkit.getOnlinePlayers().size() < Math.max(0, config.getInt("settings.scheduler.minimum-online-players", 1))) return;
        if (hasBusyEvent()) return;

        EventMineEvent pending = plugin.getEventRegistry().get(pendingEventId);
        if (pending == null || !pending.isEnabled() || getWeight(pending.getId()) <= 0 || pending.isBusy()) {
            pendingEventId = selectWeightedEventId();
            pending = plugin.getEventRegistry().get(pendingEventId);
        }
        if (pending == null) {
            secondsUntilNextEvent = 60;
            warned = false;
            return;
        }

        if (secondsUntilNextEvent > 0) {
            int warning = Math.max(0, config.getInt("settings.scheduler.broadcast-before-seconds", 60));
            if (!warned && warning > 0 && secondsUntilNextEvent == warning) {
                Map<String, String> placeholders = new java.util.HashMap<>();
                placeholders.put("event", pending.getDisplayName());
                placeholders.put("time", formatTime(secondsUntilNextEvent));
                plugin.getMessages().broadcast("upcoming", placeholders);
                warned = true;
            }
            secondsUntilNextEvent--;
            return;
        }

        lastSelectedEvent = pending.getId();
        pendingEventId = "";
        secondsUntilNextEvent = randomDelay();
        warned = false;
        plugin.getLogger().info("Starting scheduled event '" + pending.getId() + "' for season " + getCurrentSeason().getId() + ".");
        pending.startAutomatically();
    }

    private void refreshSelectionForSeason() {
        String currentSeasonId = getCurrentSeason().getId();
        if (currentSeasonId.equals(selectionSeasonId)) return;
        selectionSeasonId = currentSeasonId;
        pendingEventId = selectWeightedEventId();
        warned = false;
        plugin.getLogger().info("Season changed to " + currentSeasonId + "; upcoming event was recalculated.");
    }

    private boolean hasBusyEvent() {
        for (EventMineEvent event : plugin.getEventRegistry().getEvents()) {
            if (event.isBusy()) return true;
        }
        return false;
    }

    private String selectWeightedEventId() {
        List<EventMineEvent> eligible = new ArrayList<>();
        long total = 0L;
        for (EventMineEvent event : plugin.getEventRegistry().getEvents()) {
            if (!event.isEnabled() || event.isBusy()) continue;
            int weight = getWeight(event.getId());
            if (weight <= 0) continue;
            total += weight;
            eligible.add(event);
        }
        if (eligible.isEmpty() || total <= 0L) return "";
        long selected = (long) (random.nextDouble() * total);
        long cursor = 0L;
        for (EventMineEvent event : eligible) {
            cursor += getWeight(event.getId());
            if (selected < cursor) return event.getId();
        }
        return eligible.get(eligible.size() - 1).getId();
    }

    private String formatTime(long totalSeconds) {
        long safe = Math.max(0L, totalSeconds);
        long hours = safe / 3600L;
        long minutes = (safe % 3600L) / 60L;
        long seconds = safe % 60L;
        return hours > 0L ? String.format(Locale.ROOT, "%02d:%02d:%02d", hours, minutes, seconds)
                : String.format(Locale.ROOT, "%02d:%02d", minutes, seconds);
    }

    private int randomDelay() {
        int minimum = Math.max(1, config.getInt("settings.scheduler.minimum-delay-seconds", 3600));
        int maximum = Math.max(minimum, config.getInt("settings.scheduler.maximum-delay-seconds", 7200));
        if (maximum == minimum) return minimum;
        return minimum + random.nextInt(maximum - minimum + 1);
    }
}
