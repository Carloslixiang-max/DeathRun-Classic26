package pl.mrstudios.deathrun.arena.listener;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.classic.vote.ClassicVoteService;

public final class ClassicVoteListener implements Listener {

    private final ClassicVoteService voteService;

    @Inject
    public ClassicVoteListener(@NotNull ClassicVoteService voteService) {
        this.voteService = voteService;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(@NotNull InventoryClickEvent event) {
        if (!this.voteService.isVoteInventory(event.getView().getTopInventory()))
            return;

        event.setCancelled(true);
        if (event.getRawSlot() < 0 || event.getRawSlot() >= event.getView().getTopInventory().getSize())
            return;

        if (event.getWhoClicked() instanceof org.bukkit.entity.Player player)
            this.voteService.select(event);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(@NotNull InventoryDragEvent event) {
        if (this.voteService.isVoteInventory(event.getView().getTopInventory()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAdmitted(pl.mrstudios.deathrun.api.arena.event.arena.ArenaUserJoinedEvent event) {
        var player = event.getUser().asBukkit();
        if (player != null && voteService.isVoting(player.getUniqueId())) voteService.leave(player, false);
    }

    @EventHandler
    public void onQuit(@NotNull PlayerQuitEvent event) {
        this.voteService.leave(event.getPlayer(), false);
    }
}
