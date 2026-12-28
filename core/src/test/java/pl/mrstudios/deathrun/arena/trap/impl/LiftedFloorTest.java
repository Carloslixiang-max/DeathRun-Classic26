package pl.mrstudios.deathrun.arena.trap.impl;

import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

final class LiftedFloorTest {
    private static final UUID RACE = new UUID(0, 1);
    private static final UUID ELSEWHERE = new UUID(0, 2);

    @Test void onlyTheSoilDirectlyBeneathALiftedPieceIsCovered() {
        var f = new LiftedFloor();
        f.lifted(RACE, 29, 35, 70);
        assertTrue(f.above(RACE, 29, 34, 70));
        assertFalse(f.above(RACE, 29, 33, 70));
        assertFalse(f.above(RACE, 29, 35, 70));
        assertFalse(f.above(RACE, 29, 36, 70));
        assertFalse(f.above(RACE, 28, 34, 70));
        assertFalse(f.above(RACE, 29, 34, 71));
        assertFalse(f.above(ELSEWHERE, 29, 34, 70));
    }
    @Test void finishingOneDeviceDoesNotUnprotectAnother() {
        var a = new LiftedFloor();
        var b = new LiftedFloor();
        a.lifted(RACE, -19, -43, 3);
        b.lifted(RACE, -19, -43, 3);
        a.clear();
        assertFalse(a.above(RACE, -19, -44, 3));
        assertTrue(b.above(RACE, -19, -44, 3));
        b.clear();
        assertFalse(b.above(RACE, -19, -44, 3));
    }
    @Test void cleanupAndReopeningDoNotReuseLastRoundsFootprint() {
        var f = new LiftedFloor();
        for (int x=26; x<=39; x++) f.lifted(RACE, x, 35, 70);
        for (int z=70; z<=73; z++) f.lifted(RACE, 39, 35, z);
        assertFalse(f.above(RACE, 32, 34, 71));
        assertTrue(f.above(RACE, 39, 34, 73));
        f.clear();
        f.clear();
        f.lifted(RACE, 32, 35, 71);
        assertTrue(f.above(RACE, 32, 34, 71));
        assertFalse(f.above(RACE, 39, 34, 73));
        assertFalse(f.above(RACE, 29, 34, 70));
    }
}
