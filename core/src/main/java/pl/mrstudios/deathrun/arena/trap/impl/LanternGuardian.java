package pl.mrstudios.deathrun.arena.trap.impl;

import org.bukkit.*;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;
import java.util.ArrayList;
import static org.bukkit.Material.*;

/**
 * Ceramic guardian shown on peaceful worlds. ClassicTrapEffectListener still
 * owns the hit volume. No mob spawning, drops, AI or permanent block changes.
 */
final class LanternGuardian {
    private final List<BlockDisplay> pieces = new ArrayList<>();
    private final Location base;

    LanternGuardian(Location origin) {
        this.base = origin.clone();
        base.setYaw(0); base.setPitch(0);
    }

    void show() {
        try {
            box(0, 1.6, 0, 2.4, 2.55, 1.2, WAXED_OXIDIZED_COPPER);
            box(0, 1.3, 0, 2.6, .36, 1.4, GOLD_BLOCK);
            box(0, 2.7, 0, 2.8, .9, 1.5, DARK_PRISMARINE);
            box(0, 2.7, 0, .65, .65, 1.6, OCHRE_FROGLIGHT);
            box(0, 4.2, 0, 2.75, 2.05, 1.73, RED_TERRACOTTA);
            box(0, 3.55, 0, 1.6, .25, 1.85, POLISHED_BLACKSTONE);
            box(0, 3.96, 0, .45, .56, 2.15, GOLD_BLOCK);
            box(0, 5.12, 0, 3.4, .42, 2.06, DARK_PRISMARINE);
            box(0, 5.54, 0, 2.58, .48, 1.61, WAXED_WEATHERED_COPPER);
            box(0, 5.9, 0, .6, .66, 1.2, GOLD_BLOCK);
            for (int side : new int[]{-1,1}) {
                box(.7*side, .15, 0, .83, 2.6, 1, POLISHED_BLACKSTONE_BRICKS);
                box(.7*side, -.83, 0, .99, .58, 1.45, GOLD_BLOCK);
                box(1.76*side, 2.45, 0, 1.2, 1.5, 1.45, WAXED_WEATHERED_COPPER);
                box(2.03*side, 1.18, 0, .88, 1.36, .91, RED_TERRACOTTA);
                box(2.03*side, .5, 0, 1.12, .68, 1.33, GOLD_BLOCK);
                box(.68*side, 4.32, 0, .96, .51, 1.85, POLISHED_BLACKSTONE);
                box(.64*side, 4.32, 0, .49, .36, 1.95, OCHRE_FROGLIGHT);
                box(1.44*side, 4.24, 0, .34, .76, .95, GOLD_BLOCK);
                box(1.68*side, 5.5, 0, .39, 1.1, .64, GOLD_BLOCK);
                box(1.99*side, 6.03, 0, .5, .62, .45, OCHRE_FROGLIGHT);
            }
        } catch (RuntimeException e) { hide(); throw e; }
    }

    private void box(double x, double y, double z, double w, double h, double d, Material material) {
        pieces.add(base.getWorld().spawn(base, BlockDisplay.class, display -> {
            display.setBlock(material.createBlockData());
            display.setPersistent(false);
            display.setInvulnerable(true);
            display.setGravity(false);
            display.setViewRange(.95f);
            display.setBrightness(new Display.Brightness(13,15));
            display.setTransformation(new Transformation(
                    new Vector3f((float)(x-w/2),(float)(y-h/2),(float)(z-d/2)),
                    new Quaternionf(), new Vector3f((float)w,(float)h,(float)d), new Quaternionf()));
        }));
    }
    void hide() {
        pieces.forEach(BlockDisplay::remove);
        pieces.clear();
    }
}

