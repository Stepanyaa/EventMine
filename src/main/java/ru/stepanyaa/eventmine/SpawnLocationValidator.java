package ru.stepanyaa.eventmine;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.Plugin;
import ru.stepanyaa.eventmine.platform.PlatformBridge;

import java.lang.reflect.Method;
import java.util.Locale;

public final class SpawnLocationValidator {
    private static volatile boolean worldGuardWarningLogged;

    private SpawnLocationValidator() {
    }

    public static boolean isSafeGround(Block block) {
        if (block == null || !block.getType().isSolid() || block.isLiquid()) return false;
        String name = block.getType().name();
        if (name.endsWith("_LEAVES") || name.endsWith("_LOG") || name.endsWith("_WOOD")
                || name.endsWith("_STEM") || name.endsWith("_HYPHAE") || name.endsWith("_ROOTS")
                || name.equals("MUSHROOM_BLOCK") || name.equals("MUSHROOM_STEM")
                || name.equals("CACTUS") || name.equals("BAMBOO") || name.equals("BAMBOO_SAPLING")
                || name.equals("SUGAR_CANE") || name.equals("VINE") || name.equals("GLOW_LICHEN")) {
            return false;
        }
        return true;
    }

    public static int getGroundY(World world, int x, int z) {
        if (world == null) return 0;
        int minHeight = getMinHeight(world);
        int highest = world.getHighestBlockYAt(x, z);
        for (int y = highest; y > minHeight; y--) {
            Block block = world.getBlockAt(x, y, z);
            if (isSafeGround(block)) return y;
        }
        return minHeight;
    }

    public static int getAreaGroundY(EventMinePlugin plugin, World world, int centerX, int centerZ,
                                     int radiusX, int radiusZ) {
        if (world == null) return 0;
        int highestGround = getMinHeight(world);
        PlatformBridge platform = plugin.getPlatform();
        int sampleY = world.getSpawnLocation().getBlockY();
        for (int dx = -Math.max(0, radiusX); dx <= Math.max(0, radiusX); dx++) {
            for (int dz = -Math.max(0, radiusZ); dz <= Math.max(0, radiusZ); dz++) {
                Location sample = new Location(world, centerX + dx + 0.5, sampleY, centerZ + dz + 0.5);
                if (!platform.ownsLocation(sample)) return Integer.MIN_VALUE;
                int groundY = getGroundY(world, centerX + dx, centerZ + dz);
                if (groundY > highestGround) highestGround = groundY;
            }
        }
        return highestGround;
    }

    public static boolean isWorldGuardAllowed(Plugin plugin, Location location) {
        if (location == null || location.getWorld() == null) return false;
        WorldGuardAccess access = createWorldGuardAccess(plugin, location);
        return access.isAllowed(location);
    }

    public static boolean isSafeArea(EventMinePlugin plugin, World world, int centerX, int surfaceY, int centerZ,
                                     int radiusX, int radiusZ, int clearHeight) {
        if (world == null) return false;
        PlatformBridge platform = plugin.getPlatform();
        int safeRadiusX = Math.max(0, radiusX);
        int safeRadiusZ = Math.max(0, radiusZ);
        int topY = Math.min(world.getMaxHeight() - 1, surfaceY + Math.max(2, clearHeight));
        if (surfaceY < getMinHeight(world) || surfaceY + 1 >= world.getMaxHeight() || topY <= surfaceY + 1) return false;

        Location queryOrigin = new Location(world, centerX + 0.5, surfaceY + 0.5, centerZ + 0.5);
        WorldGuardAccess worldGuard = createWorldGuardAccess(plugin, queryOrigin);
        if (!worldGuard.isAvailable()) return false;

        for (int dx = -safeRadiusX; dx <= safeRadiusX; dx++) {
            for (int dz = -safeRadiusZ; dz <= safeRadiusZ; dz++) {
                int x = centerX + dx;
                int z = centerZ + dz;
                Location regionBase = new Location(world, x + 0.5, surfaceY + 1.0, z + 0.5);
                if (!platform.ownsLocation(regionBase) || !world.getWorldBorder().isInside(regionBase)) return false;

                int columnSurface = getGroundY(world, x, z);
                if (columnSurface > surfaceY || columnSurface < surfaceY - 4) return false;
                Block floor = world.getBlockAt(x, columnSurface, z);
                if (!isSafeGround(floor)) return false;
                Location floorLocation = new Location(world, x + 0.5, columnSurface + 0.5, z + 0.5);
                if (!worldGuard.isAllowed(floorLocation)) return false;

                for (int y = columnSurface + 1; y <= topY; y++) {
                    Location checkLocation = new Location(world, x + 0.5, y + 0.5, z + 0.5);
                    if (!worldGuard.isAllowed(checkLocation)) return false;
                    Block clearanceBlock = world.getBlockAt(x, y, z);
                    if (!clearanceBlock.isPassable() || clearanceBlock.isLiquid()) return false;
                }
            }
        }
        return true;
    }

    private static WorldGuardAccess createWorldGuardAccess(Plugin plugin, Location sampleLocation) {
        Plugin worldGuard = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (worldGuard == null || !worldGuard.isEnabled()) return WorldGuardAccess.disabled();

        try {
            ClassLoader worldGuardLoader = worldGuard.getClass().getClassLoader();
            Plugin worldEdit = Bukkit.getPluginManager().getPlugin("WorldEdit");
            ClassLoader worldEditLoader = worldEdit == null
                    ? worldGuardLoader : worldEdit.getClass().getClassLoader();

            Class<?> worldGuardType = Class.forName("com.sk89q.worldguard.WorldGuard", true, worldGuardLoader);
            Object instance = worldGuardType.getMethod("getInstance").invoke(null);
            Object platform = worldGuardType.getMethod("getPlatform").invoke(instance);
            Class<?> platformType = Class.forName("com.sk89q.worldguard.WorldGuardPlatform", true, worldGuardLoader);
            Object container = platformType.getMethod("getRegionContainer").invoke(platform);
            Class<?> containerType = Class.forName("com.sk89q.worldguard.protection.regions.RegionContainer", true, worldGuardLoader);
            Object query = containerType.getMethod("createQuery").invoke(container);

            Class<?> adapterType = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter", true, worldEditLoader);
            Method adapt = adapterType.getMethod("adapt", Location.class);
            Object adapted = adapt.invoke(null, sampleLocation);
            Class<?> queryType = Class.forName("com.sk89q.worldguard.protection.regions.RegionQuery", true, worldGuardLoader);
            Method applicableMethod = null;
            for (Method method : queryType.getMethods()) {
                if (!"getApplicableRegions".equals(method.getName()) || method.getParameterTypes().length != 1) continue;
                if (method.getParameterTypes()[0].isInstance(adapted)) {
                    applicableMethod = method;
                    break;
                }
            }
            if (applicableMethod == null) throw new NoSuchMethodException("RegionQuery#getApplicableRegions");

            Class<?> applicableType = Class.forName("com.sk89q.worldguard.protection.ApplicableRegionSet", true, worldGuardLoader);
            Method getRegions = applicableType.getMethod("getRegions");
            Class<?> protectedRegionType = Class.forName("com.sk89q.worldguard.protection.regions.ProtectedRegion", true, worldGuardLoader);
            Method getId = protectedRegionType.getMethod("getId");
            return WorldGuardAccess.enabled(plugin, query, adapt, applicableMethod, getRegions, getId);
        } catch (ReflectiveOperationException | LinkageError exception) {
            warnWorldGuardFailure(plugin, exception);
            return WorldGuardAccess.blocked(plugin);
        }
    }

    private static synchronized void warnWorldGuardFailure(Plugin plugin, Throwable exception) {
        if (worldGuardWarningLogged) return;
        worldGuardWarningLogged = true;
        plugin.getLogger().severe("WorldGuard is installed, but EventMine could not query its regions. Event spawning is blocked until the WorldGuard API can be accessed: "
                + exception.getClass().getSimpleName() + (exception.getMessage() == null ? "" : ": " + exception.getMessage()));
    }

    private static int getMinHeight(World world) {
        if (world == null) return 0;
        try {
            Object value = world.getClass().getMethod("getMinHeight").invoke(world);
            return value instanceof Integer ? (Integer) value : 0;
        } catch (ReflectiveOperationException ignored) {
            return 0;
        }
    }

    private static final class WorldGuardAccess {
        private final boolean enabled;
        private final boolean available;
        private final Object query;
        private final Method adapt;
        private final Method applicableRegions;
        private final Method getRegions;
        private final Method getId;
        private final Plugin plugin;

        private WorldGuardAccess(boolean enabled, boolean available, Object query, Method adapt,
                                 Method applicableRegions, Method getRegions, Method getId, Plugin plugin) {
            this.enabled = enabled;
            this.available = available;
            this.query = query;
            this.adapt = adapt;
            this.applicableRegions = applicableRegions;
            this.getRegions = getRegions;
            this.getId = getId;
            this.plugin = plugin;
        }

        private static WorldGuardAccess disabled() {
            return new WorldGuardAccess(false, true, null, null, null, null, null, null);
        }

        private static WorldGuardAccess blocked(Plugin plugin) {
            return new WorldGuardAccess(true, false, null, null, null, null, null, plugin);
        }

        private static WorldGuardAccess enabled(Plugin plugin, Object query, Method adapt, Method applicableRegions,
                                                Method getRegions, Method getId) {
            return new WorldGuardAccess(true, true, query, adapt, applicableRegions, getRegions, getId, plugin);
        }

        private boolean isAvailable() {
            return available;
        }

        private boolean isAllowed(Location location) {
            if (!enabled) return true;
            if (!available || location == null || location.getWorld() == null) return false;
            try {
                Object adapted = adapt.invoke(null, location);
                Object applicable = applicableRegions.invoke(query, adapted);
                Object regionResult = getRegions.invoke(applicable);
                if (!(regionResult instanceof Iterable)) return false;
                for (Object region : (Iterable<?>) regionResult) {
                    Object id = getId.invoke(region);
                    if (id == null) continue;
                    String regionId = String.valueOf(id).toLowerCase(Locale.ROOT);
                    if (!"__global__".equals(regionId)) return false;
                }
                return true;
            } catch (ReflectiveOperationException | LinkageError exception) {
                if (plugin != null) warnWorldGuardFailure(plugin, exception);
                return false;
            }
        }
    }
}
