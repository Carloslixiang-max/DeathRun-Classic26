package pl.mrstudios.deathrun.arena.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;

import static org.bukkit.event.EventPriority.MONITOR;
import static org.bukkit.event.block.Action.PHYSICAL;

public class ArenaTeleportPadListener implements Listener {

    private final ArenaManager arenaManager;

    @Inject
    public ArenaTeleportPadListener(
            @NotNull ArenaManager arenaManager
    ) {
        this.arenaManager = arenaManager;
    }

    @EventHandler(priority = MONITOR)
    public void onPlayerEnterPlate(
            @NotNull PlayerInteractEvent event
    ) {

        if (event.getAction() != PHYSICAL)
            return;

        if (event.getClickedBlock() == null)
            return;

        if (!event.getClickedBlock().getType().name().endsWith("_PRESSURE_PLATE"))
            return;

        var player = event.getPlayer();
        var runtime = this.arenaManager.runtimeForPlayer(player);
        if (runtime == null || runtime.arena().getGameState() != pl.mrstudios.deathrun.api.arena.enums.GameState.PLAYING
                || runtime.service().barrierTimerForDisplay() > 0)
            return;
        var user = runtime.arena().getUser(player);
        if (user == null || user.isEliminated() || user.getRole() == pl.mrstudios.deathrun.api.arena.user.enums.Role.SPECTATOR)
            return;
        MapConfiguration.MapDefinition map = runtime.map();

        // ArenaBlockActionListener cancels PHYSICAL to suppress vanilla redstone.
        // The configured pad is handled here independently of that cancellation.
        map.teleportPads
                .stream()
                .filter(teleportPad -> teleportPad.padLocation() != null
                        && teleportPad.padLocation().getWorld() != null
                        && teleportPad.teleportLocation() != null
                        && teleportPad.teleportLocation().getWorld() != null)
                .filter(teleportPad -> teleportPad.padLocation().getWorld().getUID()
                        .equals(event.getClickedBlock().getWorld().getUID()))
                .filter(teleportPad -> teleportPad.padLocation().getBlockX() == event.getClickedBlock().getX()
                        && teleportPad.padLocation().getBlockY() == event.getClickedBlock().getY()
                        && teleportPad.padLocation().getBlockZ() == event.getClickedBlock().getZ())
                .findFirst()
                .ifPresent(teleportPad -> {
                    var target = teleportPad.teleportLocation().clone();
                    if (!player.teleport(target.clone()) || this.arenaManager.runtimeForPlayer(player) != runtime
                            || runtime.arena().getUser(player) != user) return;
                    var actual = player.getLocation();
                    if (!target.getWorld().equals(actual.getWorld()) || actual.distanceSquared(target) > 1.0) return;
                    player.setVelocity(new org.bukkit.util.Vector());
                    player.setFallDistance(0);
                });

    }

}
