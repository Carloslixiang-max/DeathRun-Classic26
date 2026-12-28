package pl.mrstudios.deathrun.arena.trap.impl;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.data.BlockData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pl.mrstudios.deathrun.api.arena.trap.annotations.Serializable;
import pl.mrstudios.deathrun.arena.trap.Trap;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.time.Duration.ofSeconds;
import static java.util.Optional.ofNullable;
import static org.bukkit.Material.AIR;

public class TrapDisappearingBlocks extends Trap {

    @Serializable
    private Material material;

    private final LiftedFloor liftedFloor = new LiftedFloor();

    public boolean liftedAbove(UUID world, int x, int y, int z) {
        return this.liftedFloor.above(world, x, y, z);
    }

    /* Data */
    protected final Map<Location, BlockData> backup = new HashMap<>();

    @Override
    public void start() {
        if (this.abortIfAnyNullWorldLocation("start"))
            return;

        super.locations.forEach((location) -> {
            var block = location.getBlock();
            if (block.getType().isAir()) return;
            this.backup.putIfAbsent(location, block.getBlockData());
            this.liftedFloor.lifted(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
            block.setType(AIR, false);
        });
    }

    @Override
    public void end() {
        try {
            this.backup.forEach((key, value) -> key.getBlock().setBlockData(value, false));
            this.backup.clear();
        } finally {
            this.liftedFloor.clear();
        }
    }

    @Override
    public void setExtra(
            @Nullable Object... objects
    ) {
        ofNullable(objects)
                .filter((array) -> array.length > 0)
                .ifPresent((array) -> this.material = (Material) array[0]);
    }

    @Override
    public @NotNull List<Location> filter(
            @NotNull List<Location> list,
            @Nullable Object... objects
    ) {
        return ofNullable(objects)
                .filter((array) -> array.length > 0)
                .map((array) -> (Material) array[0])
                .map(
                        (material) -> list.stream()
                        .filter((location) -> location != null && location.getWorld() != null)
                                .filter((location) -> location.getBlock().getType() == material)
                                .toList()
                ).orElseGet(() -> list.stream()
                        .filter(location -> location != null && location.getWorld() != null)
                        .toList());
    }

    @Override
    public @NotNull Duration getDuration() {
        return ofSeconds(3);
    }

    public @NotNull Material getMaterial() {
        return this.material;
    }

    public void setMaterial(
            @NotNull Material material
    ) {
        this.material = material;
    }

}
