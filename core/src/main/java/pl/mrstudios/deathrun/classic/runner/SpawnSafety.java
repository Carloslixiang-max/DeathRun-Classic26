package pl.mrstudios.deathrun.classic.runner;

import org.bukkit.Location;
import org.bukkit.Material;

/** Setup and control landings must have clear space, solid support and no immediate hazard. */
public final class SpawnSafety {
    private SpawnSafety() {}

    public static boolean isSafe(Location location) {
        if (location == null || location.getWorld() == null
                || !Double.isFinite(location.getX()) || !Double.isFinite(location.getY())
                || !Double.isFinite(location.getZ()) || !Float.isFinite(location.getYaw())
                || !Float.isFinite(location.getPitch())) return false;
        var world = location.getWorld();
        if (location.getY() < world.getMinHeight() + 1 || location.getY() + 1 >= world.getMaxHeight()) return false;
        var feet = location.getBlock();
        var head = location.clone().add(0, 1, 0).getBlock();
        var floor = location.clone().subtract(0, 1, 0).getBlock();
        return feet.isPassable() && head.isPassable() && floor.getType().isSolid()
                && !hazard(feet.getType()) && !hazard(head.getType()) && !hazard(floor.getType());
    }

    private static boolean hazard(Material material) {
        return switch (material) {
            case WATER, LAVA, POWDER_SNOW, FIRE, SOUL_FIRE, MAGMA_BLOCK, CACTUS, COBWEB,
                    WITHER_ROSE, CAMPFIRE, SOUL_CAMPFIRE, SWEET_BERRY_BUSH,
                    NETHER_PORTAL, END_PORTAL, END_GATEWAY -> true;
            default -> false;
        };
    }
}
