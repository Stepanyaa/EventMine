package ru.stepanyaa.eventmine;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public final class DefaultFileUpdater {
    private final JavaPlugin plugin;

    public DefaultFileUpdater(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    public void updateBundledFiles() {
        List<String> files = Arrays.asList(
                "config.yml",
                "seasons.yml",
                "rewards.yml",
                "languages/en_US.yml",
                "languages/ru_RU.yml",
                "languages/de_DE.yml",
                "languages/es_ES.yml",
                "languages/fr_FR.yml",
                "languages/uk_UA.yml"
        );
        for (String path : files) {
            update(path);
        }
    }

    public void update(String resourcePath) {
        File target = new File(plugin.getDataFolder(), resourcePath);
        File parent = target.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            plugin.getLogger().warning("Could not create directory for " + resourcePath);
            return;
        }
        try (InputStream stream = plugin.getResource(resourcePath)) {
            if (stream == null) {
                plugin.getLogger().warning("Bundled default file is missing: " + resourcePath);
                return;
            }
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(stream, StandardCharsets.UTF_8));
            YamlConfiguration current = target.isFile()
                    ? YamlConfiguration.loadConfiguration(target)
                    : new YamlConfiguration();
            boolean changed = !target.exists();
            for (String key : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(key)) {
                    if (!current.contains(key)) {
                        current.createSection(key);
                        changed = true;
                    }
                    continue;
                }
                if (!current.contains(key)) {
                    current.set(key, defaults.get(key));
                    changed = true;
                }
            }
            if (changed) {
                current.save(target);
                plugin.getLogger().info("Updated default file (missing settings added, existing values preserved): " + resourcePath);
            }
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not update " + resourcePath + ": " + exception.getMessage());
        }
    }
}
