package ru.stepanyaa.eventmine.platform;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

public final class PlatformDetector {
    private PlatformDetector() { }

    public static PlatformBridge detect(JavaPlugin plugin) {
        ServerVersion version;
        try {
            version = ServerVersion.parse(minecraftVersion());
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("Could not determine the Minecraft server version: " + exception.getMessage(), exception);
        }
        if (!version.isSupported()) {
            throw new IllegalStateException("EventMine 2.0.0 supports Minecraft 1.16.5 - 26.3. Detected: " + version);
        }
        String serverName = plugin.getServer().getName().toLowerCase(Locale.ROOT);
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer", false, plugin.getClass().getClassLoader());
            return new FoliaBridge(plugin);
        } catch (ClassNotFoundException exception) {
            if (serverName.contains("folia")) return new FoliaBridge(plugin);
            return new BukkitBridge(plugin);
        }
    }

    public static String minecraftVersion() {
        String version = Bukkit.getBukkitVersion();
        int dash = version.indexOf('-');
        return dash > 0 ? version.substring(0, dash) : version;
    }
}
