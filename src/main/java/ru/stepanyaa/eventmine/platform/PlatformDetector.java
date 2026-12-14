package ru.stepanyaa.eventmine.platform;

import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

public final class PlatformDetector {
    private PlatformDetector() { }

    public static PlatformBridge detect(JavaPlugin plugin) {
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
