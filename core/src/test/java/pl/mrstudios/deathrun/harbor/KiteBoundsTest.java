package pl.mrstudios.deathrun.harbor;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

class KiteBoundsTest {
    @Test void waitingAndClosedGridDoNotHaveARunningStart() {
        assertTrue(KiteBounds.foyer(.5, Y + 5, -26.5));
        assertFalse(KiteBounds.foyer(.5, Y + 1, -26.5));
        assertFalse(KiteBounds.foyer(.5, Y + 5, START));
        for (int z : new int[]{0,2}) for(int x : new int[]{-2,0,2})
            assertTrue(KiteBounds.staging(x+.5,Y+1,z+.5));
        assertFalse(KiteBounds.staging(0, Y+2, START));
        assertFalse(KiteBounds.staging(0, Y-1, 2));
    }

    @Test void allPlayableTilesAndLandingsRemainInTheCorrectRole() {
        KiteRoute route = new KiteRoute();
        for (int z = MIN_Z; z <= MAX_Z; z++) for(int x = MIN_X; x <= MAX_X; x++) {
            Tile t = route.tile(x,z);
            if(t == null) continue;
            double y = Y + 1 + t.height();
            assertTrue(KiteBounds.race(x+.5, y, z+.5));
            assertTrue(KiteBounds.race(x+.5, y+1.26, z+.5));
            assertFalse(KiteBounds.balcony(x+.5, y, z+.5));
        }
        for (var s : route.stations()) {
            assertTrue(KiteBounds.balcony(13.24,Y+5,s.buttonZ()+.5));
            assertFalse(KiteBounds.race(10.25,Y+5,s.buttonZ()+.5));
        }
        assertFalse(KiteBounds.race(0,Y-.51,51));
        assertTrue(KiteBounds.race(0,Y-.49,51));
        assertFalse(KiteBounds.race(Double.NaN,Y,12));
    }

    @Test void galleryIsInsideTheSpectatingEnvelope() {
        assertTrue(KiteBounds.view(.5,Y+3.5,END+5.5));
        assertFalse(KiteBounds.view(0,SEA,END));
        assertFalse(KiteBounds.view(0,Y+5,END+25));
    }
}
