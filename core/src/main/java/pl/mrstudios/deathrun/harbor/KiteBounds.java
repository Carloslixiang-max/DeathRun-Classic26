package pl.mrstudios.deathrun.harbor;

import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

/** The open sky and the distant houses are scenery, not additional playable lanes. */
public final class KiteBounds {
    private KiteBounds() {}

    public static boolean foyer(double x, double y, double z) {
        return x >= -15.5 && x <= 16.5 && z >= -37.5 && z <= -10.5
                && y >= Y + 3 && y < Y + 15;
    }

    public static boolean staging(double x, double y, double z) {
        return x >= -5.5 && x <= 6.5 && z >= MIN_Z - .5 && z < START
                && y >= Y + .25 && y < Y + 6;
    }

    public static boolean balcony(double x, double y, double z) {
        return x >= 9.65 && x <= 16.8 && z >= 1 && z < END + 3
                && y >= Y + DEATH_DECK && y < Y + DEATH_DECK + 7;
    }

    public static boolean race(double x, double y, double z) {
        // Normal jumps can overhang the last tile. The lip of the operator deck (x=10)
        // is never a valid way to run around a missing floor or a checkpoint.
        return x > MIN_X - 1 && x < 9.6 && z > MIN_Z - 1 && z < MAX_Z + 1.6
                && y >= Y - .5 && y <= Y + 17;
    }

    public static boolean view(double x, double y, double z) {
        return x >= -25 && x <= 32 && z >= -10 && z < END + 17 && y > Y - 8 && y < Y + 42;
    }
}
