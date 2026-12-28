package pl.mrstudios.deathrun.arena.checkpoint;

import org.junit.jupiter.api.Test;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CheckpointOrderTest {
    private Checkpoint cp(int id, String name) { return new Checkpoint(id, null, List.of(), name); }

    @Test void reorderingMovesCustomSpawnsAndFinishWithTheirCheckpoint() {
        var map = new MapConfiguration.MapDefinition();
        map.arenaCheckpoints = new ArrayList<>(List.of(cp(3,"finish"), cp(1,"first"), cp(2,"custom")));
        map.arenaFinishCheckpointId = 3;
        map.arenaCustomCheckpointSpawns = new ArrayList<>(List.of(2,3));
        CheckpointOrder.normalize(map);
        assertEquals(List.of("finish","first","custom"),map.arenaCheckpoints.stream().map(Checkpoint::name).toList());
        assertEquals(List.of(1,3),map.arenaCustomCheckpointSpawns);
        assertEquals(1,map.arenaFinishCheckpointId);
        CheckpointOrder.normalize(map);
        assertEquals(List.of(1,3),map.arenaCustomCheckpointSpawns);
    }

    @Test void deletingBeforeFinishDoesNotClearFinishWhenNewIdEqualsDeletedId() {
        var map = new MapConfiguration.MapDefinition();
        map.arenaCheckpoints = new ArrayList<>(List.of(cp(1,"first"), cp(3,"finish")));
        map.arenaFinishCheckpointId = 3;
        map.arenaCustomCheckpointSpawns = new ArrayList<>(List.of(2,3));
        CheckpointOrder.normalize(map);
        assertEquals(2,map.arenaFinishCheckpointId);
        assertEquals(List.of(2),map.arenaCustomCheckpointSpawns);
    }

    @Test void deletingFinishAndLastCheckpointClearsObsoleteMetadata() {
        var map = new MapConfiguration.MapDefinition();
        map.arenaCheckpoints = new ArrayList<>(List.of(cp(1,"first")));
        map.arenaFinishCheckpointId = 3;
        map.arenaCustomCheckpointSpawns = new ArrayList<>(List.of(3));
        CheckpointOrder.normalize(map);
        assertNull(map.arenaFinishCheckpointId);
        assertTrue(map.arenaCustomCheckpointSpawns.isEmpty());
        map.arenaCheckpoints.clear();
        CheckpointOrder.normalize(map);
        assertNull(map.arenaFinishCheckpointId);
        assertTrue(map.arenaCustomCheckpointSpawns.isEmpty());
    }
}
