package pl.mrstudios.deathrun.arena.listener;

import org.bukkit.Server;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.api.arena.user.IUser;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.classic.trap.TrapActivationService;
import pl.mrstudios.deathrun.classic.playtest.PlaytestTraceService;
import pl.mrstudios.deathrun.config.Configuration;

import static org.bukkit.event.EventPriority.HIGHEST;
import static org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK;
import static pl.mrstudios.deathrun.api.arena.user.enums.Role.DEATH;

public class ArenaButtonClickListener implements Listener {

    private final ArenaManager arenaManager;
    private final Configuration configuration;
    private final TrapActivationService activationService;
    private final PlaytestTraceService trace;
    private final pl.mrstudios.deathrun.classic.death.DeathNavigatorService navigator;

    @Inject
    public ArenaButtonClickListener(
            @NotNull ArenaManager arenaManager,
            @NotNull Plugin plugin,
            @NotNull Server server,
            @NotNull Configuration configuration,
            @NotNull PlaytestTraceService trace
    ) {
        this.arenaManager = arenaManager;
        this.configuration = configuration;
        this.activationService = new TrapActivationService(plugin, server, configuration);
        this.trace = trace;
        this.navigator = new pl.mrstudios.deathrun.classic.death.DeathNavigatorService(plugin);
    }

    @EventHandler(priority = HIGHEST)
    public void onArenaButtonClick(@NotNull PlayerInteractEvent event) {
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || event.isCancelled())
            return;
        if (event.getClickedBlock() == null || event.getAction() != RIGHT_CLICK_BLOCK)
            return;
        if (!event.getClickedBlock().getType().name().endsWith("_BUTTON"))
            return;

        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeForPlayer(event.getPlayer());
        if (runtime == null)
            return;
        IUser user = runtime.arena().getUser(event.getPlayer());
        if (user == null || user.getRole() != DEATH)
            return;

        int trapIndex = -1;
        for (int i = 0; i < runtime.map().arenaTraps.size(); i++) {
            var button = runtime.map().arenaTraps.get(i).getButton();
            if (button == null || button.getWorld() == null || !button.getWorld().getUID().equals(event.getClickedBlock().getWorld().getUID()))
                continue;
            if (button.getBlockX() == event.getClickedBlock().getX()
                    && button.getBlockY() == event.getClickedBlock().getY()
                    && button.getBlockZ() == event.getClickedBlock().getZ()) {
                trapIndex = i;
                break;
            }
        }
        if (trapIndex < 0)
            return;

        event.setCancelled(true);
        TrapActivationService.ActivationResult result = this.activationService.activate(event.getPlayer(), runtime, trapIndex);
        if (result == TrapActivationService.ActivationResult.ACTIVATED || result == TrapActivationService.ActivationResult.COOLDOWN) {
            pl.mrstudios.deathrun.classic.death.DeathNavigatorService.select(event.getPlayer(), trapIndex);
            boolean success = result == TrapActivationService.ActivationResult.ACTIVATED;
            String hint = success ? "已激活" : "还需 " + ((this.activationService.cooldownRemainingMillis(runtime.mapId(),trapIndex)+999L)/1000L) + " 秒";
            event.getPlayer().sendActionBar(net.kyori.adventure.text.Component.text(
                    this.navigator.selectionLabel(event.getPlayer(),runtime) + "   " + hint, success ?
                    net.kyori.adventure.text.format.NamedTextColor.GREEN : net.kyori.adventure.text.format.NamedTextColor.GOLD));
        }
        this.trace.record(runtime.mapId(), "TRAP_INPUT",
                "player=" + event.getPlayer().getName()
                        + " method=BUTTON index=" + (trapIndex + 1)
                        + " result=" + result);
        if (result == TrapActivationService.ActivationResult.COOLDOWN)
            event.getPlayer().playSound(event.getPlayer().getLocation(), this.configuration.plugin().arenaSoundTrapDelay, 1.0f, 1.0f);
    }


}
