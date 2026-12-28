package pl.mrstudios.deathrun.classic.tobee;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.WallSign;
import org.bukkit.util.Vector;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.classic.tobee.ToBeeCandidateProfileService.BlockPos;
import pl.mrstudios.deathrun.classic.runner.SpawnSafety;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** A legacy button can be high above the operator's podium. Link each reviewed
 * instruction sign to its configured remote switch. No block or tile edits. */
public final class MeadowControls {
    private MeadowControls() {}
    private static final Map<BlockPos,BlockPos> SIGNS = ToBeeSignTranslations.actionSignsByButton();
    private static final Map<BlockPos,BlockPos> WIRES = SIGNS.entrySet().stream()
            .collect(Collectors.toUnmodifiableMap(Map.Entry::getValue,Map.Entry::getKey));
    private static final List<Integer> STAGES = List.of(3, 5, 7, 9, 11, 16);
    public static int points(String id, boolean friends, List<Integer> actual, int slot) {
        if (slot < 0 || slot >= actual.size()) return 0;
        if (friends && ToBeeCandidateProfileService.MAP_ID.equals(id)
                && actual.size() == STAGES.size() && actual.stream().allMatch(i -> Integer.valueOf(0).equals(i)))
            return STAGES.get(slot);
        return actual.get(slot) == null ? 0 : Math.max(0,actual.get(slot));
    }
    static BlockPos plaque(BlockPos switchPos) { return SIGNS.get(switchPos); }
    static BlockPos control(BlockPos plaque) { return WIRES.get(plaque); }
    static boolean sign(Block block) {
        return block.getType().name().endsWith("_SIGN") && !block.getType().name().contains("HANGING");
    }
    static Location aimed(World w, BlockPos source, Location foot) {
        if (!SpawnSafety.isSafe(foot)) return null;
        var at = plaque(source);
        if (at == null) return null;
        var board = w.getBlockAt(at.x(),at.y(),at.z());
        if (!sign(board)) return null;
        var target = board.getLocation().add(.5,.73,.5);
        if (board.getBlockData() instanceof WallSign wall) {
            target.subtract(wall.getFacing().getDirection().multiply(.41));
            target.setY(at.y()+.52);
        }
        Vector direction = target.toVector().subtract(foot.toVector().add(new Vector(0,1.62,0)));
        if (direction.lengthSquared() > 4*4 || direction.lengthSquared() < .01) return null;
        return foot.setDirection(direction);
    }

    public static int bySign(ArenaManager.ArenaRuntime runtime, Block clicked, Location eye) {
        if (clicked == null || !ToBeeCandidateProfileService.MAP_ID.equals(runtime.mapId())
                || !sign(clicked) || clicked.getWorld() != eye.getWorld()
                || eye.distanceSquared(clicked.getLocation().add(.5,.5,.5)) > 5*5) return -1;
        var wire = control(new BlockPos(clicked.getX(),clicked.getY(),clicked.getZ()));
        if (wire == null) return -1;
        var list = runtime.map().arenaTraps;
        for (int i=0;i<list.size();i++) {
            var b=list.get(i).getButton();
            if (b != null && clicked.getWorld()==b.getWorld() && b.getBlockX()==wire.x()
                    && b.getBlockY()==wire.y() && b.getBlockZ()==wire.z()) return i;
        }
        return -1;
    }
}
