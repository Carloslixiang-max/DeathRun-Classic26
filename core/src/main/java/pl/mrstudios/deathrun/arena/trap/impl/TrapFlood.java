package pl.mrstudios.deathrun.arena.trap.impl;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import java.time.Duration;
import static java.time.Duration.ofSeconds;
import static org.bukkit.Material.WATER;

public final class TrapFlood extends ClassicBlockSwapTrap {
    public static boolean filledCell(pl.mrstudios.deathrun.api.arena.trap.ITrap trap, org.bukkit.Location feet) {
        if (!(trap instanceof TrapFlood) || feet.getWorld() == null) return false;
        for (var cell : trap.getLocations()) {
            if (cell != null && feet.getWorld() == cell.getWorld() && feet.getBlockX() == cell.getBlockX()
                    && feet.getBlockZ() == cell.getBlockZ() && feet.getBlockY() == cell.getBlockY())
                return true;
        }
        return false;
    }

    @Override protected @NotNull Material replacement() { return WATER; }
    @Override protected @NotNull Duration activeDuration() { return ofSeconds(4); }
}
