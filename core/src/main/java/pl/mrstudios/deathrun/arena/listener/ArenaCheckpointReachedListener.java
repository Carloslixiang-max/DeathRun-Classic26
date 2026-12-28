package pl.mrstudios.deathrun.arena.listener;

import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Server;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pl.mrstudios.commons.bukkit.item.ItemBuilder;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.api.arena.event.user.UserArenaCheckpointEvent;
import pl.mrstudios.deathrun.api.arena.event.user.UserArenaFinishedEvent;
import pl.mrstudios.deathrun.api.arena.user.IUser;
import pl.mrstudios.deathrun.arena.Arena;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.arena.checkpoint.Checkpoint;
import pl.mrstudios.deathrun.arena.win.WinMapManager;
import pl.mrstudios.deathrun.config.Configuration;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import pl.mrstudios.deathrun.plugin.Entrypoint;
import pl.mrstudios.deathrun.reward.RewardService;
import pl.mrstudios.deathrun.classic.checkpoint.SegmentAabb;
import pl.mrstudios.deathrun.classic.score.ClassicScoring;
import pl.mrstudios.deathrun.classic.playtest.PlaytestTraceService;

import java.awt.image.BufferedImage;
import java.util.Objects;

import static java.lang.String.valueOf;
import static java.time.Duration.ofMillis;
import static java.time.Duration.ofSeconds;
import static java.util.Optional.ofNullable;
import static net.kyori.adventure.text.minimessage.MiniMessage.miniMessage;
import static net.kyori.adventure.title.Title.Times.times;
import static net.kyori.adventure.title.Title.title;
import static org.bukkit.GameMode.ADVENTURE;
import static org.bukkit.Material.NETHER_PORTAL;
import static org.bukkit.Material.RED_BED;
import static org.bukkit.event.EventPriority.MONITOR;
import static org.bukkit.inventory.ItemFlag.values;
import static pl.mrstudios.deathrun.api.arena.enums.GameState.PLAYING;
import static pl.mrstudios.deathrun.api.arena.user.enums.Role.RUNNER;
import static pl.mrstudios.deathrun.api.arena.user.enums.Role.SPECTATOR;

public class ArenaCheckpointReachedListener implements Listener {

    private final pl.mrstudios.deathrun.classic.checkpoint.LocationBoundsCache bounds = new pl.mrstudios.deathrun.classic.checkpoint.LocationBoundsCache();
    private final ArenaManager arenaManager;
    private final PlaytestTraceService trace;
    private final Plugin plugin;
    private final Server server;
    private final Configuration configuration;
        private final WinMapManager winMapManager;
        private final RewardService rewardService;

    @Inject
    public ArenaCheckpointReachedListener(
            @NotNull ArenaManager arenaManager,
            @NotNull Plugin plugin,
            @NotNull Server server,
                        @NotNull Configuration configuration,
                        @NotNull WinMapManager winMapManager,
                        @NotNull RewardService rewardService,
                        @NotNull PlaytestTraceService trace
    ) {
        this.arenaManager = arenaManager;
        this.trace = trace;
        this.plugin = plugin;
        this.server = server;
        this.configuration = configuration;
                this.winMapManager = winMapManager;
                this.rewardService = rewardService;
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = MONITOR, ignoreCancelled = true)
    public void onPlayerMove(
            @NotNull PlayerMoveEvent event
    ) {
        if (event instanceof PlayerTeleportEvent || event.getTo() == null || event.getFrom() == null)
            return;

                if (event.getFrom().getWorld() != null && event.getTo().getWorld() != null
                                && !event.getFrom().getWorld().getUID().equals(event.getTo().getWorld().getUID()))
                        return;

        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()
                && event.getTo().getBlock().getType() != NETHER_PORTAL)
            return;

                this.processCheckpoint(event.getPlayer(), event.getFrom(), event.getTo(), "move");

    }

    @EventHandler(priority = MONITOR)
    public void onPlayerPortal(
            @NotNull PlayerPortalEvent event
    ) {
                this.processCheckpoint(event.getPlayer(), event.getFrom(), event.getFrom(), "portal");
        }

        @EventHandler(priority = MONITOR, ignoreCancelled = true)
        public void onPlayerTeleport(
                        @NotNull PlayerTeleportEvent event
        ) {
                if (event.getTo() == null)
                        return;

                // Teleports must not sweep the whole path: an internal respawn/start
                // teleport can cross later checkpoint boxes geometrically. Only test the
                // destination point; high-speed normal movement is handled by PlayerMoveEvent.
                this.processCheckpoint(event.getPlayer(), event.getTo(), event.getTo(), "teleport");
    }

    private void processCheckpoint(
            @NotNull org.bukkit.entity.Player player,
            @NotNull Location from,
            @NotNull Location to,
            @NotNull String source
    ) {
        if (this.arenaManager.isRunnerRespawning(player)) return;
        Arena arena = this.arenaManager.arenaForPlayer(player);
        if (source.equals("move") && player.getWorld().equals(from.getWorld())
                && player.getLocation().distanceSquared(from) > 0.0001
                && player.getLocation().distanceSquared(to) > 0.0001)
            return; // An earlier hazard listener respawned the player; discard the old move.
        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeForPlayer(player);
        MapConfiguration.MapDefinition map = this.arenaManager.mapForPlayer(player);
                if (arena == null || map == null || runtime == null)
            return;

                                if (arena.getGameState() != PLAYING)
            return;

        if (runtime.service().barrierTimerForDisplay() > 0)
            return;

        if (map.arenaCheckpoints.isEmpty())
            return;

        IUser user = arena.getUser(player);
                                if (user == null)
            return;

                                if (user.getRole() != RUNNER || user.isEliminated())
            return;

                int lastCompletedIndex = -1;
                if (user.getCheckpoint() != null) {
                        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
                                if (map.arenaCheckpoints.get(i).id().equals(user.getCheckpoint().id())) {
                                        lastCompletedIndex = i;
                                        break;
                                }
                        }
                }

                int expectedIndex = lastCompletedIndex + 1;
                if (expectedIndex >= map.arenaCheckpoints.size()) return;
                int touchedIndex = expectedIndex;
                Checkpoint checkpoint = map.arenaCheckpoints.get(expectedIndex);
                // An already completed gate must not mask the expected gate in a swept move.
                if (!this.sweptTouchesCheckpoint(checkpoint, from, to)) return;
                var previousCheckpoint = user.getCheckpoint();

        UserArenaCheckpointEvent userArenaCheckpointEvent = new UserArenaCheckpointEvent(user, checkpoint);
        this.server.getPluginManager().callEvent(userArenaCheckpointEvent);

        if (this.arenaManager.runtimeForPlayer(player) != runtime || arena.getUser(player) != user
                || arena.getGameState() != PLAYING || user.getRole() != RUNNER || user.isEliminated()
                || user.getCheckpoint() != previousCheckpoint) return;
        user.setCheckpoint(checkpoint);

        Checkpoint finishCheckpoint = this.finishCheckpoint(map);
        int finishIndex = finishCheckpoint == null ? -1 : map.arenaCheckpoints.indexOf(finishCheckpoint);
        boolean reachedFinishCheckpoint = finishIndex >= 0 && touchedIndex == finishIndex;

        int livesBefore = user.getLives();
        int pointsBefore = user.getRoundPoints();
        int awardedPoints = this.checkpointPoints(map, touchedIndex);
        user.setRoundPoints(ClassicScoring.afterCheckpointPoints(
                user.getRoundPoints(),
                awardedPoints
        ));
        user.setLives(ClassicScoring.afterCheckpointLives(user.getLives(), reachedFinishCheckpoint));

        // Record the applied result now; next-tick reads can include another CP,
        // a death or round reset instead of this checkpoint's outcome.
        this.trace.record(runtime.mapId(), "CHECKPOINT", "player=" + user.getName()
                + " cp=" + checkpoint.id()
                + " finish=" + reachedFinishCheckpoint
                + " livesBefore=" + livesBefore + " lives=" + user.getLives()
                + " pointsBefore=" + pointsBefore + " awardedPoints=" + awardedPoints
                + " points=" + user.getRoundPoints() + " eliminated=" + user.isEliminated());

        boolean harbor = pl.mrstudios.deathrun.harbor.KiteCourse.harbor(player.getWorld()) || pl.mrstudios.deathrun.harbor.SkyCourse.owns(player.getWorld());
        if (harbor) {
            if (!reachedFinishCheckpoint) player.sendActionBar(miniMessage().deserialize(
                    "<#ffd06d>" + checkpoint.id() + "/"+map.arenaCheckpoints.size()+"   <#fff9ed>" + this.displayCheckpointName(checkpoint)
                    + "    <#64efc7>+2 命    <#ffd06d>+" + awardedPoints + " 分"));
        } else player.showTitle(
                title(
                        miniMessage().deserialize(
                                this.configuration.language().arenaCheckpointTitle
                                        .replace("<checkpoint>", valueOf(checkpoint.id()))
                        ),
                        miniMessage().deserialize(
                                this.configuration.language().arenaCheckpointSubtitle
                                        .replace("<checkpoint>", valueOf(checkpoint.id()))
                        ),
                        times(ofMillis(250), ofSeconds(3), ofMillis(250))
                )
        );

        player.playSound(
                player.getLocation(),
                this.configuration.plugin().arenaSoundCheckpointReached,
                this.configuration.plugin().arenaSoundCheckpointReachedVolume,
                this.configuration.plugin().arenaSoundCheckpointReachedPitch
        );
        if (!harbor) player.sendMessage(miniMessage().deserialize(
                this.configuration.language().chatMessageArenaCheckpointReached
                        .replace("<checkpoint>", valueOf(checkpoint.id()))
                        .replace("<checkpointName>", this.displayCheckpointName(checkpoint))
        ));

        boolean completedFullSequence = touchedIndex == map.arenaCheckpoints.size() - 1;

        if (!completedFullSequence || !reachedFinishCheckpoint)
            return;

        int finishPointsBefore = user.getRoundPoints();
        user.setRoundPoints(ClassicScoring.afterFinishPoints(user.getRoundPoints(), user.getLives()));

        arena.results().finish(user.getUniqueId());
        arena.setFinishedRuns(arena.getFinishedRuns() + 1);

        int position = arena.getFinishedRuns(), time = arena.getElapsedTime();
        int remainingBefore = arena.getRemainingTime();
        arena.setRemainingTime(ClassicScoring.remainingAfterFinish(remainingBefore, position));
        // Commit the result before external callbacks. A finish handler or reward
        // command may leave/stop/rejoin; old work must never clear a restored inventory.
        user.setRole(SPECTATOR);
        pl.mrstudios.deathrun.classic.strafe.ClassicStrafeService.clearCooldowns(player.getUniqueId());
        this.rewardService.recordRunnerFinish(player.getUniqueId(), runtime.mapId());
        this.server.getPluginManager().callEvent(
                new UserArenaFinishedEvent(user, time, position)
        );
        if (!this.ownsFinishedSession(player, runtime, user)) return;

        this.rewardService.rewardRunnerFinish(player, runtime.mapId(), position);
        if (!this.ownsFinishedSession(player, runtime, user)) return;

        this.trace.record(runtime.mapId(), "FINISH", "player=" + user.getName()
                + " position=" + position + " time=" + time
                + " lives=" + user.getLives() + " pointsBefore=" + finishPointsBefore
                + " points=" + user.getRoundPoints() + " remainingBefore=" + remainingBefore
                + " remaining=" + arena.getRemainingTime());

        player.showTitle(
                title(
                        miniMessage().deserialize(
                                this.configuration.language().arenaFinishTitle
                                        .replace("<position>", valueOf(position))
                                        .replace("<seconds>", valueOf(time))
                        ),
                        miniMessage().deserialize(
                                this.configuration.language().arenaFinishSubtitle
                                        .replace("<position>", valueOf(position))
                                        .replace("<seconds>", valueOf(time))
                        ),
                        times(ofMillis(250), ofSeconds(3), ofMillis(250))
                )
        );

        player.playSound(
                player.getLocation(),
                this.configuration.plugin().arenaSoundPlayerFinished,
                this.configuration.plugin().arenaSoundPlayerFinishedVolume,
                this.configuration.plugin().arenaSoundPlayerFinishedPitch
        );

        ofNullable(this.arenaManager.runtimeForPlayer(player))
                .ifPresent((runtimeHandle) -> runtimeHandle.service().removeBackgroundSongPlayer(player));

        // Landing inside a finish gate may itself be a teleport callback. Moving
        // synchronously from inside it lets the outer teleport undo the move.
        Location gallery = pl.mrstudios.deathrun.harbor.KiteCourse.harbor(player.getWorld())
                ? pl.mrstudios.deathrun.harbor.KiteCourse.gallery(player.getWorld())
                : pl.mrstudios.deathrun.harbor.SkyCourse.owns(player.getWorld()) ? pl.mrstudios.deathrun.harbor.SkyCourse.gallery(player.getWorld())
                : map.arenaCheckpoints.get(0).spawn().clone();
        this.server.getScheduler().runTask(this.plugin, () -> {
            if (!player.isOnline() || !this.ownsFinishedSession(player, runtime, user)) return;
            if (!player.teleport(gallery.clone())) return;
            if (!this.ownsFinishedSession(player, runtime, user)) return;
            player.setVelocity(new org.bukkit.util.Vector());
            player.setFallDistance(0);
        });
        if (!this.ownsFinishedSession(player, runtime, user)) return;
        arena.getUsers().stream()
                .map(IUser::asBukkit)
                .filter(Objects::nonNull)
                .forEach((target) -> target.sendMessage(miniMessage().deserialize(
                        this.configuration.language().chatMessageArenaPlayerFinished
                                .replace("<player>", this.safePlayerName(player))
                                .replace("<seconds>", valueOf(time))
                                .replace("<finishPosition>", valueOf(position))
                )));

        this.configuration.language().chatMessageGameEndSpectator.stream()
                .map(miniMessage()::deserialize)
                .forEach((component) -> player.sendMessage(component));

        player.setAllowFlight(true);
        player.setGameMode(ADVENTURE);
        if (harbor) player.setFlying(true);
        arena.getUsers()
                .stream().map(IUser::asBukkit)
                .filter(Objects::nonNull).forEach(
                        (target) -> target.hidePlayer(this.plugin, player)
                );

        player.getInventory().clear();
        player.getInventory().setItem(
                8, new ItemBuilder(RED_BED)
                        .name(miniMessage().deserialize(this.configuration.language().arenaItemLeaveName))
                        .itemFlags(values())
                        .build()
        );

        BufferedImage parchmentImage = this.plugin instanceof Entrypoint entrypoint
                ? entrypoint.getWinParchmentImage()
                : null;
        this.plugin.getLogger().info("[DR-DBG] Runner finished: player=" + player.getName()
                + " map=" + map.id
                + " position=" + position
                + " timeSeconds=" + time
                + " parchmentLoaded=" + (parchmentImage != null));
        this.winMapManager.giveWinMap(player, parchmentImage, position, time);

    }

    private boolean ownsFinishedSession(org.bukkit.entity.Player player, ArenaManager.ArenaRuntime runtime, IUser user) {
        return this.arenaManager.runtimeForPlayer(player) == runtime
                && runtime.arena().getUser(player) == user
                && runtime.arena().getGameState() == PLAYING && user.getRole() == SPECTATOR;
    }

        private @Nullable Checkpoint finishCheckpoint(
                        @NotNull MapConfiguration.MapDefinition map
        ) {
        if (map.arenaCheckpoints.isEmpty())
                        return null;

                if (map.arenaFinishCheckpointId == null)
                        return map.arenaCheckpoints.get(map.arenaCheckpoints.size() - 1);

                return map.arenaCheckpoints.stream()
                                .filter((checkpoint) -> checkpoint.id().equals(map.arenaFinishCheckpointId))
                                .findFirst()
                                .orElseGet(() -> map.arenaCheckpoints.get(map.arenaCheckpoints.size() - 1));
        }

    private boolean sweptTouchesCheckpoint(
            @NotNull Checkpoint checkpoint,
            @NotNull Location from,
            @NotNull Location to
    ) {
        return this.bounds.touches(checkpoint, checkpoint.locations(), from, to, 1.0);
    }

    private int checkpointPoints(@NotNull MapConfiguration.MapDefinition map, int index) {
        return pl.mrstudios.deathrun.classic.tobee.MeadowControls.points(
                map.id, this.arenaManager.friends().includes(map.id),map.arenaCheckpointPoints,index);
    }

    private @NotNull String safePlayerName(
            @NotNull org.bukkit.entity.Player player
    ) {
        String stripped = ChatColor.stripColor(player.getDisplayName());
        return stripped == null || stripped.isBlank() ? player.getName() : stripped;
    }

        private @NotNull String displayCheckpointName(
                        @NotNull Checkpoint checkpoint
        ) {
                if (checkpoint.name() == null || checkpoint.name().isBlank())
                        return "#" + checkpoint.id();

                return checkpoint.name();
        }

}
