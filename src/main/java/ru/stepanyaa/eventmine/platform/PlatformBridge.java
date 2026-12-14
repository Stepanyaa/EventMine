package ru.stepanyaa.eventmine.platform;

import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.entity.Entity;

public interface PlatformBridge {
    String getName();
    boolean isFolia();
    boolean ownsLocation(Location location);
    boolean teleport(Entity entity, Location location);
    PlatformTask runGlobal(Runnable task);
    PlatformTask runGlobalLater(Runnable task, long delayTicks);
    PlatformTask runGlobalTimer(Runnable task, long delayTicks, long periodTicks);
    PlatformTask runRegion(Location location, Runnable task);
    PlatformTask runRegionLater(Location location, Runnable task, long delayTicks);
    PlatformTask runRegionTimer(Location location, Runnable task, long delayTicks, long periodTicks);
    PlatformTask runEntity(Entity entity, Runnable task);
    PlatformTask runEntityLater(Entity entity, Runnable task, long delayTicks);
    PlatformTask runEntityTimer(Entity entity, Runnable task, long delayTicks, long periodTicks);
    void executeGlobal(Runnable task);
    void setChunkForceLoaded(Chunk chunk, boolean forceLoaded);
}
