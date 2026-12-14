package ru.stepanyaa.eventmine;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class MessageManager {
    private final EventMinePlugin plugin;
    private volatile Map<String, YamlConfiguration> languages = Collections.emptyMap();

    public MessageManager(EventMinePlugin plugin) {
        this.plugin = plugin;
        load();
    }

    public synchronized void load() {
        Map<String, YamlConfiguration> loaded = new HashMap<>();
        String[] available = {"ru_RU", "en_US", "de_DE", "es_ES", "fr_FR", "uk_UA"};
        for (String language : available) {
            String resource = "languages/" + language + ".yml";
            File file = new File(plugin.getDataFolder(), resource);
            new DefaultFileUpdater(plugin).update(resource);
            loaded.put(language, YamlConfiguration.loadConfiguration(file));
        }
        languages = Collections.unmodifiableMap(loaded);
    }

    public String get(String key) {
        return get(key, null, Collections.emptyMap());
    }

    public String get(String key, CommandSender recipient) {
        return get(key, recipient, Collections.emptyMap());
    }

    public String get(String key, CommandSender recipient, Map<String, String> placeholders) {
        String language = resolveLanguage(recipient);
        YamlConfiguration selected = languages.get(language);
        YamlConfiguration fallback = languages.get(defaultLanguage());
        String message = plugin.getConfig().getString("custom-messages." + key);
        if (message == null && selected != null) {
            message = selected.getString(key);
        }
        if (message == null && fallback != null) {
            message = fallback.getString(key);
        }
        if (message == null) {
            message = "Missing message: " + key;
        }
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            message = message.replace("%" + entry.getKey() + "%", entry.getValue());
        }
        if (plugin.getConfig().getBoolean("settings.prefix-enabled", false) && !key.startsWith("gui.")) {
            String prefix = applyColors(plugin.getConfig().getString("settings.prefix", "&8[&6EventMine&8] &r"));
            message = prefix + message;
        }
        if (recipient instanceof Player && plugin.getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                org.bukkit.plugin.Plugin placeholderPlugin = plugin.getServer().getPluginManager().getPlugin("PlaceholderAPI");
                if (placeholderPlugin == null) return colorize(message);
                Class<?> placeholderApi = Class.forName("me.clip.placeholderapi.PlaceholderAPI", false, placeholderPlugin.getClass().getClassLoader());
                message = (String) placeholderApi.getMethod("setPlaceholders", Player.class, String.class).invoke(null, (Player) recipient, message);
            } catch (ReflectiveOperationException | LinkageError exception) {
                plugin.getLogger().warning("PlaceholderAPI integration failed: " + exception.getMessage());
            }
        }
        return colorize(message);
    }

    public String colorize(String input) {
        return TextUtil.colorize(applyColors(input));
    }

    public void send(CommandSender recipient, String key, Map<String, String> placeholders) {
        recipient.sendMessage(get(key, recipient, placeholders));
    }

    public void send(CommandSender recipient, String key) {
        recipient.sendMessage(get(key, recipient));
    }

    public void broadcast(String key, Map<String, String> placeholders) {
        plugin.getPlatform().executeGlobal(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.getPlatform().runEntity(player, () -> player.sendMessage(get(key, player, placeholders)));
            }
            Bukkit.getConsoleSender().sendMessage(get(key, Bukkit.getConsoleSender(), placeholders));
        });
    }

    public void broadcast(String key) {
        broadcast(key, Collections.emptyMap());
    }

    public void broadcastEvent(String key, Map<String, String> placeholders) {
        String soundName = plugin.getConfig().getString("settings.event-notification-sound", "BLOCK_NOTE_BLOCK_PLING");
        float volume = (float) plugin.getConfig().getDouble("settings.event-notification-volume", 0.9);
        float pitch = (float) plugin.getConfig().getDouble("settings.event-notification-pitch", 1.0);
        broadcastEvent(key, placeholders, soundName, volume, pitch);
    }

    public void broadcastEvent(String key, Map<String, String> placeholders, String soundName,
                               float volume, float pitch) {
        Sound sound;
        try {
            sound = Sound.valueOf(soundName == null ? "BLOCK_NOTE_BLOCK_PLING" : soundName.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            sound = Sound.BLOCK_NOTE_BLOCK_PLING;
        }
        final Sound notificationSound = sound;
        final float notificationVolume = Math.max(0.0f, volume);
        final float notificationPitch = Math.max(0.01f, pitch);
        plugin.getPlatform().executeGlobal(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                plugin.getPlatform().runEntity(player, () -> {
                    player.sendMessage(get(key, player, placeholders));
                    player.playSound(player.getLocation(), notificationSound, notificationVolume, notificationPitch);
                });
            }
            Bukkit.getConsoleSender().sendMessage(get(key, Bukkit.getConsoleSender(), placeholders));
        });
    }

    public String resolveLanguage(CommandSender recipient) {
        String configured = plugin.getConfig().getString("settings.language", "auto");
        if (!"auto".equalsIgnoreCase(configured)) {
            String normalized = normalize(configured);
            if (languages.containsKey(normalized)) {
                return normalized;
            }
            switch (normalized.toLowerCase(Locale.ROOT).split("_")[0]) {
                case "en": return "en_US";
                case "ru": return "ru_RU";
                case "uk": return "uk_UA";
                case "de": return "de_DE";
                case "es": return "es_ES";
                case "fr": return "fr_FR";
                default: return defaultLanguage();
            }
        }
        if (recipient instanceof Player) {
            String locale = ((Player) recipient).getLocale();
            String normalized = normalize(locale);
            if (languages.containsKey(normalized)) {
                return normalized;
            }
            String languagePrefix = locale == null ? "" : locale.toLowerCase(Locale.ROOT).split("[_-]")[0];
            switch (languagePrefix) {
                case "en": return "en_US";
                case "ru": return "ru_RU";
                case "uk": return "uk_UA";
                case "de": return "de_DE";
                case "es": return "es_ES";
                case "fr": return "fr_FR";
                default: return defaultLanguage();
            }
        }
        return defaultLanguage();
    }

    public String defaultLanguage() {
        String language = normalize(plugin.getConfig().getString("settings.default-language", "en_US"));
        if (languages.containsKey(language)) {
            return language;
        }
        switch (language.toLowerCase(Locale.ROOT).split("_")[0]) {
            case "en": return "en_US";
            case "ru": return "ru_RU";
            case "uk": return "uk_UA";
            case "de": return "de_DE";
            case "es": return "es_ES";
            case "fr": return "fr_FR";
            default: return "en_US";
        }
    }

    private String normalize(String language) {
        if (language == null || language.trim().isEmpty()) {
            return "en_US";
        }
        String value = language.trim().replace('-', '_');
        String[] parts = value.split("_", 2);
        if (parts.length == 1) {
            return parts[0].toLowerCase(Locale.ROOT);
        }
        return parts[0].toLowerCase(Locale.ROOT) + "_" + parts[1].toUpperCase(Locale.ROOT);
    }

    private String applyColors(String input) {
        if (input == null) {
            return "";
        }
        String[] keys = {"primary", "secondary", "accent", "success", "error", "warning", "info"};
        for (String key : keys) {
            String value = plugin.getConfig().getString("settings.colors." + key);
            if (value != null) {
                input = input.replace("%color_" + key + "%", value);
            }
        }
        return input;
    }
}
