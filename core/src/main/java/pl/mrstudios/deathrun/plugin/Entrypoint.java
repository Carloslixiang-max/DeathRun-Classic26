package pl.mrstudios.deathrun.plugin;

import com.sk89q.worldedit.WorldEdit;
import dev.rollczi.litecommands.LiteCommands;
import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.argument.ArgumentKey;
import dev.rollczi.litecommands.suggestion.SuggestionResult;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.commons.inject.Injector;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.arena.listener.*;
import pl.mrstudios.deathrun.arena.Arena;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.arena.listener.ArenaBoosterListener;
import pl.mrstudios.deathrun.arena.listener.ArenaCheckpointReachedListener;
import pl.mrstudios.deathrun.arena.listener.ArenaClickItemListener;
import pl.mrstudios.deathrun.arena.listener.ArenaInventoryActionListener;
import pl.mrstudios.deathrun.arena.listener.ArenaMapSelectorListener;
import pl.mrstudios.deathrun.arena.listener.ArenaSignBreakListener;
import pl.mrstudios.deathrun.arena.listener.ArenaSignCreateListener;
import pl.mrstudios.deathrun.arena.listener.ArenaSignInteractListener;
import pl.mrstudios.deathrun.arena.sign.SignManager;
import pl.mrstudios.deathrun.arena.win.WinMapManager;
import pl.mrstudios.deathrun.arena.selector.MapSelectorService;
import pl.mrstudios.deathrun.arena.trap.TrapRegistry;
import pl.mrstudios.deathrun.arena.trap.impl.*;
import pl.mrstudios.deathrun.command.CommandDeathRun;
import pl.mrstudios.deathrun.command.handler.InvalidCommandUsageHandler;
import pl.mrstudios.deathrun.command.handler.NoCommandPermissionsHandler;
import pl.mrstudios.deathrun.config.Configuration;
import pl.mrstudios.deathrun.config.ConfigurationFactory;
import pl.mrstudios.deathrun.config.impl.LanguageConfiguration;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import pl.mrstudios.deathrun.config.impl.PluginConfiguration;
import pl.mrstudios.deathrun.exception.MissingDependencyException;
import pl.mrstudios.deathrun.placeholder.DeathRunPlaceholderExpansion;
import pl.mrstudios.deathrun.player.PlayerStatisticsService;
import pl.mrstudios.deathrun.reward.RewardService;
import pl.mrstudios.deathrun.classic.trap.TrapActivationService;
import pl.mrstudios.deathrun.classic.vote.ClassicVoteService;
import pl.mrstudios.deathrun.classic.playtest.PlaytestTraceService;
import org.bukkit.map.MapPalette;
import org.jetbrains.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import static com.sk89q.worldedit.WorldEdit.getInstance;
import static dev.rollczi.litecommands.annotations.LiteCommandsAnnotations.of;
import static dev.rollczi.litecommands.bukkit.LiteCommandsBukkit.builder;
import static dev.rollczi.litecommands.schematic.SchematicFormat.angleBrackets;
import static java.util.Arrays.asList;
import static pl.mrstudios.deathrun.api.API.apiInstance;
import static pl.mrstudios.deathrun.api.API.createInstance;

@SuppressWarnings("all")
public class Entrypoint extends JavaPlugin {

    private ArenaManager arenaManager;
    private TrapRegistry trapRegistry;
    private SignManager signManager;
    private WinMapManager winMapManager;
    private PlayerStatisticsService playerStatisticsService;
    private RewardService rewardService;
    private ClassicVoteService classicVoteService;
    private PlaytestTraceService playtestTraceService;
    private volatile BufferedImage winParchmentImage;
    private volatile BufferedImage loseParchmentImage;

    private Configuration configuration;
    private ConfigurationFactory configurationFactory;

    private Injector injector;
    private WorldEdit worldEdit;
    private LiteCommands<CommandSender> liteCommands;

    @Override
    public void onEnable() {

        /* Dependency Check */
        if (!this.getServer().getPluginManager().isPluginEnabled("WorldEdit"))
            throw new MissingDependencyException("You must have WorldEdit 7.4.5+ installed on your server to use this plugin.");

        /* World Edit */
        this.worldEdit = getInstance();

        /* Configuration */
        this.configurationFactory = new ConfigurationFactory(this.getDataFolder().toPath());
        this.configuration = new Configuration(
                this.configurationFactory.produce(PluginConfiguration.class, "config.yml"),
                this.configurationFactory.produce(LanguageConfiguration.class, "language.yml"),
                this.configurationFactory.produce(MapConfiguration.class, "map.yml")
        );
        this.playerStatisticsService = new PlayerStatisticsService(this);
        this.rewardService = new RewardService(this, this.configuration);

        /* Data Folders */
        File songsDirectory = new File(this.getDataFolder(), "songs");
        if (!songsDirectory.exists() && !songsDirectory.mkdirs())
            this.getLogger().warning("Failed to create songs directory: " + songsDirectory.getAbsolutePath());

        /* Win Map Manager */
        this.winMapManager = new WinMapManager();
        this.winMapManager.initialize(this, 16);
        this.getLogger().info("[DR-DBG] Win map manager created and initialized.");
        this.loadParchmentImagesAsync();

        /* Arena Manager */
        this.arenaManager = new ArenaManager(this, this.getServer(), this.configuration, this.winMapManager, this.rewardService);
        this.classicVoteService = new ClassicVoteService(this, this.configuration, this.arenaManager);
        this.playtestTraceService = new PlaytestTraceService(this, this.arenaManager);
        this.signManager = new SignManager(this, this.arenaManager, this.configuration);
        this.arenaManager.setSignManager(this.signManager);

        /* Trap Registry */
        this.trapRegistry = new TrapRegistry();

        /* Initialize Injector */
        this.injector = new Injector()

                /* Bukkit */
                .register(Plugin.class, this)
                .register(Server.class, this.getServer())

                /* World Edit */
                .register(WorldEdit.class, this.worldEdit)

                /* Plugin Stuff */
                .register(ArenaManager.class, this.arenaManager)
                .register(SignManager.class, this.signManager)
                .register(WinMapManager.class, this.winMapManager)
                .register(RewardService.class, this.rewardService)
                .register(TrapRegistry.class, this.trapRegistry)
                .register(PlayerStatisticsService.class, this.playerStatisticsService)
                .register(MapSelectorService.class, new MapSelectorService(this, this.configuration, this.arenaManager))
                .register(ClassicVoteService.class, this.classicVoteService)
                .register(PlaytestTraceService.class, this.playtestTraceService)
                .register(Configuration.class, this.configuration);

        this.arenaManager.configureFriends(pl.mrstudios.deathrun.harbor.Friends.load(this));
        this.arenaManager.initialize();
        this.signManager.loadSigns();

        // Crash/reload recovery must also work for players who were already online
        // before this plugin instance enabled.
        for (Player onlinePlayer : this.getServer().getOnlinePlayers())
            if (this.arenaManager.hasPendingSnapshot(onlinePlayer))
                this.arenaManager.restorePendingSnapshot(onlinePlayer);

        /* Register Traps */
        asList(
                TrapTNT.class,
                TrapAppearingBlocks.class,
                TrapDisappearingBlocks.class,
                TrapArrows.class,
                TrapParticles.class
        ).forEach(this.trapRegistry::register);

        this.trapRegistry.register("FIRE_FLOOR", TrapFireFloor.class);
        this.trapRegistry.register("FLOOD", TrapFlood.class);
        this.trapRegistry.register("WALL_SPAWN", TrapWallSpawn.class);
        this.trapRegistry.register("LAUNCH_PLAYERS", TrapLaunchPlayers.class);
        this.trapRegistry.register("GIANT", TrapGiant.class);
        this.trapRegistry.register("FIRE_TRAIL", TrapFireTrail.class);
        this.trapRegistry.register("GLASS_FLOOR", TrapGlassFloor.class);
        this.trapRegistry.register("QUICKSAND", TrapQuicksand.class);
        this.trapRegistry.register("BLOCK_REPLACE", TrapBlockReplace.class);
        this.trapRegistry.register("DISAPPEARING_PARKOUR", TrapDisappearingParkour.class);
        this.trapRegistry.register("MINEFIELD", TrapMinefield.class);
        this.trapRegistry.register("KNOCK_BACK", TrapKnockBack.class);

        /* Register Commands */
        this.liteCommands = builder()

                /* Settings */
                .settings(settings -> settings.nativePermissions(false).fallbackPrefix("deathrun")
                        .commandsRegistry(new pl.mrstudios.deathrun.command.DeathRunCommandRegistry(this)))

                /* Handler */
                .invalidUsage(this.injector.inject(InvalidCommandUsageHandler.class))
                .missingPermission(this.injector.inject(NoCommandPermissionsHandler.class))

                /* Commands */
                .commands(of(this.injector.inject(CommandDeathRun.class)))

                /* Schematic */
                .schematicGenerator(angleBrackets())

                /* Suggesters */
                .argumentSuggestion(String.class, ArgumentKey.of("type"), SuggestionResult.of(this.trapRegistry.trapRegistryKeys()))
                .argumentSuggester(String.class, ArgumentKey.of("id"), (invocation, argument, context) ->
                    SuggestionResult.of(this.configuration.map().resolvedMaps().stream()
                        .map((map) -> {
                            String id = map.id;
                            if (id == null || id.isBlank())
                                id = this.configuration.map().normalizedMapId(map.name);
                            return id;
                        })
                        .filter((id) -> id != null && !id.isBlank())
                        .distinct()
                        .toList()
                    )
                )
                .argumentSuggester(String.class, ArgumentKey.of("map"), (invocation, argument, context) ->
                    SuggestionResult.of(java.util.stream.Stream.concat(
                            java.util.stream.Stream.of("lobby"),
                            this.arenaManager.runtimes().stream().map(ArenaManager.ArenaRuntime::map)
                                .map((map) -> {
                                    String id = map.id;
                                    if (id == null || id.isBlank())
                                        id = this.configuration.map().normalizedMapId(map.name);
                                    return id;
                                })
                                .filter((id) -> id != null && !id.isBlank())
                        )
                        .distinct()
                        .toList()
                    )
                )
                .argumentSuggestion(String.class, ArgumentKey.of("world"), SuggestionResult.of(
                    this.getServer().getWorlds().stream()
                        .map(org.bukkit.World::getName)
                        .toList()
                ))

                /* Build */
                .build();

        /* Register Listeners */
        // A partial registration could let a player join without recovery guards.
        // Class literals also make a missing listener a build error.
        List<Class<? extends Listener>> listenerClasses = List.of(
                ArenaBlockActionListener.class, ArenaBlockEffectListener.class, ArenaBoosterListener.class,
                ArenaButtonClickListener.class, ArenaCheckpointReachedListener.class,
                ArenaClickItemListener.class, ArenaEntityExplodeListener.class, ArenaFallDamageListener.class,
                ArenaFoodLevelListener.class, ArenaInventoryActionListener.class,
                ArenaMapSelectorListener.class, ArenaPlayerDamageListener.class,
                ArenaPlayerJoinKickListener.class, ArenaPlayerJoinListener.class, ArenaPlayerQuitListener.class,
                ArenaPlayerRespawnListener.class, ArenaPlayerStatsListener.class,
                ArenaPortalBlockListener.class, ArenaProjectileListener.class, ArenaSignBreakListener.class,
                ArenaSignCreateListener.class, ArenaSignInteractListener.class, ArenaTeleportPadListener.class,
                ArenaWorldListener.class, ClassicStrafeListener.class, ClassicTrapEffectListener.class,
                ClassicVoteListener.class, DeathNavigatorListener.class, PlayerRecoveryGuardListener.class,
                PlaytestTraceListener.class
        );
        for (Class<? extends Listener> type : listenerClasses) {
            try {
                this.getServer().getPluginManager().registerEvents(this.injector.inject(type), this);
            } catch (Exception exception) {
                throw new IllegalStateException("Required DeathRun listener: " + type.getName(),exception);
            }
        }
        this.getLogger().info("Registered DeathRun listeners: " + listenerClasses.size());

        /* Initialize API */
        createInstance(java.util.Objects.requireNonNullElseGet(this.arenaManager.primaryArena(), () -> new Arena("default")), this.trapRegistry);

        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new DeathRunPlaceholderExpansion(this).register();
        }

        new pl.mrstudios.deathrun.harbor.KiteWorld(this,arenaManager).prepare();
        pl.mrstudios.deathrun.harbor.SkyWorld.prepare(this,arenaManager);

        this.getLogger().info(
                "[DeathRun] Classic26 " + apiInstance().pluginVersion()
                        + " enabled on Paper " + this.getServer().getMinecraftVersion() + "."
        );

    }

    @Override
    public void onDisable() {

        TrapActivationService.shutdownAll(this.getServer());

        if (this.classicVoteService != null)
            this.classicVoteService.shutdown();

        if (this.playtestTraceService != null)
            this.playtestTraceService.shutdown();

        if (this.arenaManager != null) {
            this.arenaManager.restoreActivePlayersOnDisable();
            this.arenaManager.releaseLoadedMapWorlds();
        }

        if (this.playerStatisticsService != null)
            this.playerStatisticsService.save();

        if (this.signManager != null)
            this.signManager.shutdown();

        if (this.winMapManager != null)
            this.winMapManager.shutdown();

        if (this.liteCommands != null)
            this.liteCommands.unregister();

    }

    @Override
    public void onLoad() {
        // Intentionally no-op.
        // Backups are restored manually via setup commands, not automatically on startup,
        // so regular world changes persist across restarts.
    }

    public @Nullable BufferedImage getWinParchmentImage() {
        return this.winParchmentImage;
    }

    public @Nullable BufferedImage getLoseParchmentImage() {
        return this.loseParchmentImage;
    }

    /**
     * Hub integration v1. Main thread only. Contains no inventory, names, ranks, chat or coordinates.
     * No world loading, menu opening, permissions changes or joining via this API.
     */
    public java.util.Map<String,String> deathRunLobbyState(java.util.UUID id) {
        if (!Bukkit.isPrimaryThread()) throw new IllegalStateException("Call DeathRun lobby state on the server thread");
        var data = new java.util.LinkedHashMap<String,String>();
        data.put("api","1");
        data.put("state","OFFLINE");
        data.put("ready","false");
        var player = id == null ? null : getServer().getPlayer(id);
        if (!isEnabled() || player == null || !player.isOnline()) return java.util.Map.copyOf(data);
        var rooms = this.arenaManager;
        var active = rooms.runtimeForPlayer(player);
        var room = active;
        String state="IDLE";
        if (rooms.isRecoveryBlocked(player)) state="RESTORING";
        else if (active != null) state=switch(active.arena().getGameState()) {
            case WAITING -> "WAITING";
            case STARTING -> "COUNTDOWN";
            case PLAYING -> active.service().barrierTimerForDisplay()>0 ? "COUNTDOWN" : "PLAYING";
            case ENDING -> "ENDING";
        };
        else if (rooms.awaitingCourse(player)) {
            state="WAITING";
            room=rooms.runtimeByMapId(rooms.loadingCourse(player));
        } else if (this.signManager.isQueued(player)) {
            state="WAITING";
            room=rooms.runtimeByMapId(this.signManager.queuedMap(player));
        } else if (classicVoteService.isVoting(id)) state="VOTING";
        data.put("state",state);
        if (room == null) {
            // Prefer the opt-in original course. Otherwise only show registered, ready legacy tracks.
            room=rooms.runtimes().stream().filter(rooms::listed)
                    .min(java.util.Comparator.comparingInt(r ->
                        (switch (r.arena().getGameState()) {
                            case WAITING, STARTING -> r.arena().getUsers().size()+rooms.queuedPlayersForMap(r.mapId())+rooms.loadingPlayers(r.mapId())<rooms.maxPlayers(r.map()) ? 0 : 2;
                            default -> 4;
                        }) + (r.mapId().equals(pl.mrstudios.deathrun.harbor.Friends.COURSE) ? 0 : 1)))
                    .orElse(null);
        }
        if (room != null) {
            var arena=room.arena();
            var service=room.service();
            int capacity=rooms.maxPlayers(room.map());
            int queued=arena.getUsers().size()+rooms.queuedPlayersForMap(room.mapId())+rooms.loadingPlayers(room.mapId());
            boolean joinable=switch(arena.getGameState()) {
                case WAITING, STARTING -> true;
                default -> false;
            };
            int seconds=switch(arena.getGameState()) {
                case WAITING, ENDING -> 0;
                case STARTING -> service.startingTimerForDisplay();
                case PLAYING -> service.barrierTimerForDisplay()>0 ? service.barrierTimerForDisplay() : arena.getRemainingTime();
            };
            data.put("map",room.mapId());
            data.put("phase",rooms.awaitingCourse(player)?"LOADING":arena.getGameState().name());
            data.put("queued",Integer.toString(queued));
            data.put("capacity",Integer.toString(capacity));
            data.put("minimum",Integer.toString(service.requiredPlayersToStartForDisplay()));
            data.put("seconds",Integer.toString(Math.max(0,seconds)));
            data.put("ready",Boolean.toString(state.equals("IDLE") && rooms.registeredReady(room) && joinable && queued<capacity));
        }
        if (state.equals("VOTING")) data.put("seconds",Integer.toString(classicVoteService.secondsLeft()));
        return java.util.Map.copyOf(data);
    }

    /** Providers return immutable primitive data only. Re-check again when admitting a player. */
    public java.util.List<java.util.Map<String,String>> deathRunCourses() {
        if(!Bukkit.isPrimaryThread())throw new IllegalStateException("Use the server thread");
        if(!isEnabled() || arenaManager==null)return java.util.List.of();
        var rooms=arenaManager;
        return rooms.runtimes().stream().filter(rooms::listed)
            .sorted(java.util.Comparator.comparing(ArenaManager.ArenaRuntime::mapId))
            .map(r -> {
                int size=r.arena().getUsers().size()+rooms.queuedPlayersForMap(r.mapId())+rooms.loadingPlayers(r.mapId());
                int max=rooms.maxPlayers(r.map());
                boolean open=switch(r.arena().getGameState()) {case WAITING,STARTING->size<max;default->false;};
                return java.util.Map.of("id",r.mapId(),"phase",r.arena().getGameState().name(),
                    "ready",Boolean.toString(open),"minimum",Integer.toString(r.service().requiredPlayersToStartForDisplay()),
                    "capacity",Integer.toString(max),"queued",Integer.toString(size));
            }).toList();
    }

    public @NotNull ArenaManager getArenaManager() {
        return this.arenaManager;
    }

    public @NotNull Configuration getConfiguration() {
        return this.configuration;
    }

    public @NotNull PlayerStatisticsService getPlayerStatisticsService() {
        return this.playerStatisticsService;
    }

    private void loadParchmentImagesAsync() {
        File shared = new File(this.getDataFolder(), "parchment.png");
        File win = new File(this.getDataFolder(), "parchment_win.png");
        File lose = new File(this.getDataFolder(), "parchment_lose.png");

        this.getLogger().info("[DR-DBG] Loading win parchment from: " + win.getAbsolutePath());
        this.getLogger().info("[DR-DBG] Loading lose parchment from: " + lose.getAbsolutePath());
        this.getLogger().info("[DR-DBG] Shared fallback parchment path: " + shared.getAbsolutePath());

        this.getServer().getScheduler().runTaskAsynchronously(this, () -> {
            this.winParchmentImage = this.loadParchmentWithFallback("win", win, shared);
            this.loseParchmentImage = this.loadParchmentWithFallback("lose", lose, shared);
        });
    }

    private @Nullable BufferedImage loadParchmentWithFallback(
            @NotNull String type,
            @NotNull File preferred,
            @NotNull File sharedFallback
    ) {
        File target = preferred.exists() ? preferred : sharedFallback;
        if (!target.exists()) {
            this.getLogger().fine("Custom score map absent, using the built-in result display.");
            return null;
        }

        try {
            BufferedImage loaded = ImageIO.read(target);
            if (loaded == null) {
                this.getLogger().warning("Win map feature disabled for " + type + ": unable to decode " + target.getName() + ".");
                return null;
            }

            this.getLogger().info("[DR-DBG] " + type + " parchment loaded from " + target.getName()
                    + " size=" + loaded.getWidth() + "x" + loaded.getHeight() + " -> 128x128");
            return MapPalette.resizeImage(loaded);
        } catch (Exception exception) {
            this.getLogger().warning("Win map feature disabled for " + type + ": failed to load "
                    + target.getName() + " (" + exception.getMessage() + ").");
            return null;
        }
    }

}
