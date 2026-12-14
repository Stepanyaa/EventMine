package ru.stepanyaa.eventmine.platform;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.function.Consumer;

public final class FoliaBridge implements PlatformBridge {
    private final JavaPlugin plugin;
    private final Object globalScheduler;
    private final Object regionScheduler;
    private final Class<?> globalSchedulerType;
    private final Class<?> regionSchedulerType;
    private final Class<?> entitySchedulerType;
    private final Class<?> scheduledTaskType;

    public FoliaBridge(JavaPlugin plugin) {
        this.plugin = plugin;
        try {
            ClassLoader loader = plugin.getClass().getClassLoader();
            this.globalSchedulerType = Class.forName("io.papermc.paper.threadedregions.scheduler.GlobalRegionScheduler", false, loader);
            this.regionSchedulerType = Class.forName("io.papermc.paper.threadedregions.scheduler.RegionScheduler", false, loader);
            this.entitySchedulerType = Class.forName("io.papermc.paper.threadedregions.scheduler.EntityScheduler", false, loader);
            this.scheduledTaskType = Class.forName("io.papermc.paper.threadedregions.scheduler.ScheduledTask", false, loader);
            Object server = plugin.getServer();
            Class<?> serverType = Class.forName("org.bukkit.Server", false, loader);
            this.globalScheduler = serverType.getMethod("getGlobalRegionScheduler").invoke(server);
            this.regionScheduler = serverType.getMethod("getRegionScheduler").invoke(server);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Folia scheduler API is unavailable", exception);
        }
    }

    public String getName() { return "FOLIA"; }
    public boolean isFolia() { return true; }

    public boolean teleport(Entity entity, Location location) {
        try {
            Method method = Entity.class.getMethod("teleportAsync", Location.class);
            Object result = method.invoke(entity, location);
            if (result instanceof java.util.concurrent.CompletableFuture) {
                ((java.util.concurrent.CompletableFuture<?>) result).whenComplete((success, failure) -> {
                    if (failure != null || Boolean.FALSE.equals(success)) {
                        plugin.getLogger().warning("Folia entity teleport failed: "
                                + (failure == null ? "teleport was rejected" : failure.getMessage()));
                    }
                });
                return true;
            }
            return Boolean.TRUE.equals(result);
        } catch (ReflectiveOperationException exception) {
            plugin.getLogger().warning("Folia teleportAsync API is unavailable: " + exception.getMessage());
            return false;
        }
    }

    public boolean ownsLocation(Location location) {
        try {
            ClassLoader loader = plugin.getClass().getClassLoader();
            try {
                Class<?> bukkitType = Class.forName("org.bukkit.Bukkit", false, loader);
                Object result = bukkitType.getMethod("isOwnedByCurrentRegion", Location.class).invoke(null, location);
                return Boolean.TRUE.equals(result);
            } catch (NoSuchMethodException exception) {
                Class<?> serverType = Class.forName("org.bukkit.Server", false, loader);
                Object result = serverType.getMethod("isOwnedByCurrentRegion", Location.class).invoke(plugin.getServer(), location);
                return Boolean.TRUE.equals(result);
            }
        } catch (ReflectiveOperationException exception) {
            plugin.getLogger().warning("Could not verify Folia region ownership: " + exception.getMessage());
            return false;
        }
    }

    public PlatformTask runGlobal(Runnable task) {
        return schedule(globalScheduler, globalSchedulerType, "run",
                new Class<?>[]{Plugin.class, Consumer.class}, plugin, consumer(task));
    }

    public PlatformTask runGlobalLater(Runnable task, long delay) {
        return schedule(globalScheduler, globalSchedulerType, "runDelayed",
                new Class<?>[]{Plugin.class, Consumer.class, long.class}, plugin, consumer(task), Math.max(1L, delay));
    }

    public PlatformTask runGlobalTimer(Runnable task, long delay, long period) {
        return schedule(globalScheduler, globalSchedulerType, "runAtFixedRate",
                new Class<?>[]{Plugin.class, Consumer.class, long.class, long.class}, plugin, consumer(task), Math.max(1L, delay), Math.max(1L, period));
    }

    public PlatformTask runRegion(Location location, Runnable task) {
        return schedule(regionScheduler, regionSchedulerType, "run",
                new Class<?>[]{Plugin.class, Location.class, Consumer.class}, plugin, location, consumer(task));
    }

    public PlatformTask runRegionLater(Location location, Runnable task, long delay) {
        return schedule(regionScheduler, regionSchedulerType, "runDelayed",
                new Class<?>[]{Plugin.class, Location.class, Consumer.class, long.class}, plugin, location, consumer(task), Math.max(1L, delay));
    }

    public PlatformTask runRegionTimer(Location location, Runnable task, long delay, long period) {
        return schedule(regionScheduler, regionSchedulerType, "runAtFixedRate",
                new Class<?>[]{Plugin.class, Location.class, Consumer.class, long.class, long.class}, plugin, location, consumer(task), Math.max(1L, delay), Math.max(1L, period));
    }

    public PlatformTask runEntity(Entity entity, Runnable task) {
        return entitySchedule(entity, "run", task, 1L, 0L);
    }

    public PlatformTask runEntityLater(Entity entity, Runnable task, long delay) {
        return entitySchedule(entity, "runDelayed", task, Math.max(1L, delay), 0L);
    }

    public PlatformTask runEntityTimer(Entity entity, Runnable task, long delay, long period) {
        return entitySchedule(entity, "runAtFixedRate", task, Math.max(1L, delay), Math.max(1L, period));
    }

    public void executeGlobal(Runnable task) { runGlobal(task); }

    public void setChunkForceLoaded(final Chunk chunk, final boolean forceLoaded) {
        if (chunk == null) return;
        runGlobal(() -> chunk.setForceLoaded(forceLoaded));
    }

    private PlatformTask entitySchedule(Entity entity, String methodName, Runnable task, long delay, long period) {
        try {
            Method getScheduler = Entity.class.getMethod("getScheduler");
            Object scheduler = getScheduler.invoke(entity);
            if ("runAtFixedRate".equals(methodName)) {
                return schedule(scheduler, entitySchedulerType, methodName,
                        new Class<?>[]{Plugin.class, Consumer.class, Runnable.class, long.class, long.class},
                        plugin, consumer(task), null, delay, period);
            }
            if ("runDelayed".equals(methodName)) {
                return schedule(scheduler, entitySchedulerType, methodName,
                        new Class<?>[]{Plugin.class, Consumer.class, Runnable.class, long.class},
                        plugin, consumer(task), null, delay);
            }
            return schedule(scheduler, entitySchedulerType, methodName,
                    new Class<?>[]{Plugin.class, Consumer.class, Runnable.class},
                    plugin, consumer(task), null);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Could not access Folia entity scheduler", exception);
        }
    }

    private Consumer<Object> consumer(final Runnable task) {
        return scheduledTask -> task.run();
    }

    private PlatformTask schedule(Object scheduler, Class<?> apiType, String methodName,
                                  Class<?>[] parameterTypes, Object... arguments) {
        try {
            Object scheduled = apiType.getMethod(methodName, parameterTypes).invoke(scheduler, arguments);
            if (scheduled == null) return CancelledTask.INSTANCE;
            return new ReflectiveTask(scheduled, scheduledTaskType);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause() == null ? exception : exception.getCause();
            throw new IllegalStateException("Folia scheduling failed: " + methodName, cause);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Folia scheduler method is unavailable: " + methodName, exception);
        }
    }

    private static final class ReflectiveTask implements PlatformTask {
        private final Object handle;
        private final Class<?> apiType;
        private volatile boolean cancelled;

        private ReflectiveTask(Object handle, Class<?> apiType) {
            this.handle = handle;
            this.apiType = apiType;
        }

        public void cancel() {
            try {
                apiType.getMethod("cancel").invoke(handle);
                cancelled = true;
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Could not cancel Folia task", exception);
            }
        }

        public boolean isCancelled() {
            if (cancelled) return true;
            try {
                Object result = apiType.getMethod("isCancelled").invoke(handle);
                return result instanceof Boolean && (Boolean) result;
            } catch (ReflectiveOperationException exception) {
                return false;
            }
        }
    }

    private static final class CancelledTask implements PlatformTask {
        private static final CancelledTask INSTANCE = new CancelledTask();
        public void cancel() { }
        public boolean isCancelled() { return true; }
    }
}
