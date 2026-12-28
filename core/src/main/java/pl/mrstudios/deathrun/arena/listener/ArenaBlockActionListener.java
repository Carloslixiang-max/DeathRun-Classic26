package pl.mrstudios.deathrun.arena.listener;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockSpreadEvent;
import pl.mrstudios.deathrun.classic.trap.TrapActivationService;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.arena.ArenaManager;


import static org.bukkit.event.EventPriority.HIGHEST;
import static org.bukkit.event.block.Action.PHYSICAL;
import static org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK;

public class ArenaBlockActionListener implements Listener {


    private final ArenaManager arenaManager;

    @Inject
    public ArenaBlockActionListener(
            @NotNull ArenaManager arenaManager
    ) {
        this.arenaManager = arenaManager;
    }

    // A disappearing floor can briefly expose shaded dirt to nearby grass.
    // Prevent that one natural update. Do not overwrite soil on trap cleanup.
    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    public void onGrassSpread(@NotNull BlockSpreadEvent event) {
        var soil = event.getBlock();
        if (soil.getType() == Material.DIRT && event.getNewState().getType() == Material.GRASS_BLOCK
                && TrapActivationService.beneathLiftedFloor(soil)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = HIGHEST)
    public void onBlockBreak(
            @NotNull BlockBreakEvent event
    ) {
        if (this.shouldRestrict(event.getPlayer()))
            event.setCancelled(true);
    }

    @EventHandler(priority = HIGHEST)
    public void onBlockPlace(
            @NotNull BlockPlaceEvent event
    ) {
        if (this.shouldRestrict(event.getPlayer()))
            event.setCancelled(true);
    }

    @EventHandler(priority = HIGHEST)
    public void onPlayerInteract(
            @NotNull PlayerInteractEvent event
    ) {
        if (!this.shouldRestrict(event.getPlayer()))
            return;

        if (event.getAction() == RIGHT_CLICK_BLOCK
                && event.getClickedBlock() != null
                && event.getClickedBlock().getState() instanceof InventoryHolder)
            event.setCancelled(true);

        if (event.getAction() == PHYSICAL)
            event.setCancelled(true);

    }

    private boolean shouldRestrict(
            @NotNull Player player
    ) {
        return this.arenaManager.runtimeForPlayer(player) != null;
    }

}
