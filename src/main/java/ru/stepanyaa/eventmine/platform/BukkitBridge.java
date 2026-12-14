package ru.stepanyaa.eventmine.platform;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class BukkitBridge implements PlatformBridge {
    private final JavaPlugin plugin;
    private final String platformName;

    public BukkitBridge(JavaPlugin plugin) {
        this.plugin = plugin;
        String serverName = plugin.getServer().getName();
        if (serverName != null && serverName.toLowerCase(java.util.Locale.ROOT).contains("paper")) {
            platformName = "PAPER";
        } else {
            boolean spigot;
            try {
                Class.forName("org.spigotmc.SpigotConfig", false, plugin.getClass().getClassLoader());
                spigot = true;
            } catch (ClassNotFoundException exception) {
                spigot = false;
            }
            platformName = spigot ? "SPIGOT" : "BUKKIT";
        }
    }
    public String getName() { return platformName; }
    public boolean isFolia() { return false; }
    public boolean ownsLocation(Location location) { return true; }
    public boolean teleport(Entity entity, Location location) { return entity.teleport(location); }
    public PlatformTask runGlobal(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
            return CompletedTask.INSTANCE;
        }
        return wrap(Bukkit.getScheduler().runTask(plugin, task));
    }
    public PlatformTask runGlobalLater(Runnable task, long delay) { return wrap(Bukkit.getScheduler().runTaskLater(plugin, task, Math.max(0L, delay))); }
    public PlatformTask runGlobalTimer(Runnable task, long delay, long period) { return wrap(Bukkit.getScheduler().runTaskTimer(plugin, task, Math.max(0L, delay), Math.max(1L, period))); }
    public PlatformTask runRegion(Location location, Runnable task) { return runGlobal(task); }
    public PlatformTask runRegionLater(Location location, Runnable task, long delay) { return runGlobalLater(task, delay); }
    public PlatformTask runRegionTimer(Location location, Runnable task, long delay, long period) { return runGlobalTimer(task, delay, period); }
    public PlatformTask runEntity(Entity entity, Runnable task) { return runGlobal(task); }
    public PlatformTask runEntityLater(Entity entity, Runnable task, long delay) { return runGlobalLater(task, delay); }
    public PlatformTask runEntityTimer(Entity entity, Runnable task, long delay, long period) { return runGlobalTimer(task, delay, period); }
    public void executeGlobal(Runnable task) { runGlobal(task); }
    public void setChunkForceLoaded(final Chunk chunk, final boolean forceLoaded) {
        if (chunk == null) return;
        if (Bukkit.isPrimaryThread()) {
            chunk.setForceLoaded(forceLoaded);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> chunk.setForceLoaded(forceLoaded));
        }
    }

    private PlatformTask wrap(final BukkitTask task) {
        return new PlatformTask() {
            public void cancel() { task.cancel(); }
            public boolean isCancelled() { return task.isCancelled(); }
        };
    }

    private static final class CompletedTask implements PlatformTask {
        private static final CompletedTask INSTANCE = new CompletedTask();
        public void cancel() { }
        public boolean isCancelled() { return false; }
    }
}
