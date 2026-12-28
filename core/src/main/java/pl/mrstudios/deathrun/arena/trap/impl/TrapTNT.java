package pl.mrstudios.deathrun.arena.trap.impl;

import org.bukkit.Location;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pl.mrstudios.deathrun.arena.trap.Trap;

import java.time.Duration;
import java.util.List;

import static java.time.Duration.ofSeconds;
import static org.bukkit.Material.TNT;

public class TrapTNT extends Trap {

    @Override
    public void start() {
        if (this.abortIfAnyNullWorldLocation("start"))
            return;

        super.locations.forEach(
                (location) -> location.getWorld().spawn(location.toCenterLocation(), TNTPrimed.class, (entity) -> {
                    entity.setFuseTicks(5);
                    entity.setPersistent(false);
                    entity.setYield(0.0f);
                    entity.addScoreboardTag(pl.mrstudios.deathrun.classic.trap.DeathRunEntityTags.TRAP_EXPLOSIVE);
                    entity.setVelocity(new Vector(0, 0.125, 0));
                }));
    }

    @Override
    public void end() {}

    @Override
    public void setExtra(
            @Nullable Object... objects
    ) {}

    @Override
    public @NotNull List<Location> filter(
            @NotNull List<Location> list,
            @Nullable Object... objects
    ) {
        return list.stream()
            .filter((location) -> location != null && location.getWorld() != null)
                .filter((location) -> location.getBlock().getType() == TNT)
                .toList();
    }

    @Override
    public @NotNull Duration getDuration() {
        return ofSeconds(2);
    }

}
