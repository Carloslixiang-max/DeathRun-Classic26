package pl.mrstudios.deathrun.arena.checkpoint;

import java.util.ArrayList;
import java.util.HashSet;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;

/** Reindex metadata by checkpoint identity, never by the new numerical slot. */
public final class CheckpointOrder {
    private CheckpointOrder() {}

    public static void normalize(MapConfiguration.MapDefinition map) {
        var custom = new HashSet<>(map.arenaCustomCheckpointSpawns == null
                ? java.util.List.<Integer>of() : map.arenaCustomCheckpointSpawns);
        var checkpoints = new ArrayList<Checkpoint>();
        var customIds = new ArrayList<Integer>();
        Integer finish = null;
        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            var cp = map.arenaCheckpoints.get(i);
            int id = i + 1;
            if (cp.id().equals(map.arenaFinishCheckpointId)) finish = id;
            if (custom.contains(cp.id())) customIds.add(id);
            checkpoints.add(new Checkpoint(id, cp.spawn(), cp.locations(), cp.name()));
        }
        map.arenaCheckpoints = checkpoints;
        map.arenaCustomCheckpointSpawns = customIds;
        map.arenaFinishCheckpointId = finish;
    }
}
