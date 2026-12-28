package pl.mrstudios.deathrun.arena.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.api.arena.enums.GameState;
import pl.mrstudios.deathrun.api.arena.event.arena.ArenaGameStateChangeEvent;
import pl.mrstudios.deathrun.api.arena.user.IUser;
import pl.mrstudios.deathrun.arena.Arena;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.player.PlayerStatisticsService;
import static org.bukkit.event.EventPriority.MONITOR;

public final class ArenaPlayerStatsListener implements Listener {
    private final ArenaManager arenas;
    private final PlayerStatisticsService statistics;

    @Inject
    public ArenaPlayerStatsListener(@NotNull ArenaManager arenaManager,
                                    @NotNull PlayerStatisticsService statistics) {
        this.arenas = arenaManager;
        this.statistics = statistics;
    }

    @EventHandler(priority = MONITOR)
    public void onGameStateChange(@NotNull ArenaGameStateChangeEvent event) {
        if (event.getGameState() != GameState.ENDING || !(event.getArena() instanceof Arena arena)
                || arena.getGameState() != GameState.ENDING
                || arenas.runtimes().stream().noneMatch(rt -> rt.arena() == arena)) return;
        var present = arena.getUsers().stream().map(IUser::getUniqueId).collect(java.util.stream.Collectors.toSet());
        statistics.record(arena.results().settle(present));
    }
}
