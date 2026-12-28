package pl.mrstudios.deathrun.arena.trap.impl;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Coordinates of the solid pieces actually removed by this activation only. */
final class LiftedFloor {
    private record Piece(UUID world, int x, int y, int z) {}
    private final Set<Piece> removed = new HashSet<>();

    void lifted(UUID world, int x, int y, int z) {
        removed.add(new Piece(world, x, y, z));
    }

    boolean above(UUID world, int x, int y, int z) {
        return !removed.isEmpty() && removed.contains(new Piece(world, x, y + 1, z));
    }

    void clear() {
        removed.clear();
    }
}
