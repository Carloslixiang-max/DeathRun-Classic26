package pl.mrstudios.deathrun.arena;

import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pl.mrstudios.commons.bukkit.item.ItemBuilder;
import pl.mrstudios.deathrun.api.arena.enums.GameState;
import pl.mrstudios.deathrun.api.arena.event.arena.ArenaUserJoinedEvent;
import pl.mrstudios.deathrun.api.arena.event.arena.ArenaUserLeftEvent;
import pl.mrstudios.deathrun.api.arena.user.IUser;
import pl.mrstudios.deathrun.arena.user.User;
import pl.mrstudios.deathrun.arena.pad.TeleportPad;
import pl.mrstudios.deathrun.arena.sign.SignManager;
import pl.mrstudios.deathrun.arena.win.WinMapManager;
import pl.mrstudios.deathrun.config.Configuration;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import pl.mrstudios.deathrun.reward.RewardService;
import pl.mrstudios.deathrun.player.PlayerSnapshotService;
import pl.mrstudios.deathrun.harbor.Friends;
import pl.mrstudios.deathrun.classic.trap.TrapActivationService;
import pl.mrstudios.deathrun.classic.strafe.ClassicStrafeService;
import pl.mrstudios.deathrun.classic.death.DeathNavigatorService;
import pl.mrstudios.deathrun.classic.death.DeathRunDeathService;
import pl.mrstudios.deathrun.classic.role.ClassicRoleAllocation;

import java.util.*;

import static java.lang.Integer.MAX_VALUE;
import static java.lang.String.valueOf;
import static net.kyori.adventure.text.minimessage.MiniMessage.miniMessage;
import static org.bukkit.GameMode.ADVENTURE;
import static org.bukkit.Material.RED_BED;
import static org.bukkit.inventory.ItemFlag.values;
import static org.bukkit.potion.PotionEffectType.NIGHT_VISION;
import static org.bukkit.potion.PotionEffectType.SATURATION;
import static pl.mrstudios.deathrun.api.arena.enums.GameState.STARTING;
import static pl.mrstudios.deathrun.api.arena.enums.GameState.WAITING;
import static pl.mrstudios.deathrun.api.arena.enums.GameState.PLAYING;
import static pl.mrstudios.deathrun.api.arena.enums.GameState.ENDING;

public class ArenaManager {

    private final Plugin plugin;
    private final net.kyori.adventure.inventory.Book sourceOffer;
    public net.kyori.adventure.inventory.Book sourceOffer() { return sourceOffer; }
    private final Server server;
    private final Configuration configuration;
    private final WinMapManager winMapManager;
    private final RewardService rewardService;
    private final PlayerSnapshotService playerSnapshotService;
    private SignManager signManager;

    private final Set<String> validatedMapIds = new HashSet<>();
    private final Map<String, ArenaRuntime> runtimesByMapId = new LinkedHashMap<>();
    private final Map<UUID, String> playerMapIndex = new HashMap<>();
    private final Set<String> editLockedMaps = new HashSet<>();
    private final Set<UUID> leavingPlayers = new HashSet<>();
    // Server events fire synchronously inside teleport, mode and effect changes.
    // A nested exit must run only after the last entrance mutation has unwound.
    private final Set<UUID> preparing = new HashSet<>();
    private final Set<UUID> exitRequested = new HashSet<>();

    private boolean deferExit(UUID id) {
        if (!preparing.contains(id)) return false;
        exitRequested.add(id);
        return true;
    }
    private final Map<String,pl.mrstudios.deathrun.harbor.KiteAdmission> loaders=new LinkedHashMap<>();
    public void setKiteAdmission(pl.mrstudios.deathrun.harbor.KiteAdmission service) {
        if (!courses.containsKey(service.id()) || loaders.putIfAbsent(service.id(), service)!=null)
            throw new IllegalStateException("赛道尚未就绪或已登记");
    }
    public @Nullable String loadingCourse(Player player) {
        for (var entry:loaders.entrySet()) if(entry.getValue().requested(player))return entry.getKey();
        return null;
    }
    public boolean awaitingCourse(Player player) { return loadingCourse(player)!=null; }
    public int loadingPlayers(String id) {
        var service=loaders.get(id);
        return service!=null ? service.reservations() : 0;
    }
    private Friends friends = Friends.OFF;
    public Friends friends() { return friends; }
    public void configureFriends(Friends options) {
        if (!runtimesByMapId.isEmpty()) throw new IllegalStateException("configure before loading arenas");
        this.friends = Objects.requireNonNull(options);
        if (options.harbor()) lobbyBed();
    }
    private ItemStack bed;
    private String bedLabel;
    /** Build once per configured name, then hand every arrival a fresh copy. */
    private ItemStack lobbyBed() {
        String name=configuration.language().arenaItemLeaveName;
        if (bed == null || !Objects.equals(bedLabel,name)) {
            bed=new ItemBuilder(RED_BED).name(miniMessage().deserialize(name)).itemFlags(values()).build();
            bed.lore(List.of(pl.mrstudios.deathrun.plugin.SourceOffer.HINT));
            bedLabel=name;
        }
        return bed.clone();
    }

    private final Set<UUID> runnerRespawnTeleports = new HashSet<>();

    private final pl.mrstudios.deathrun.classic.vote.CourseHistory courseHistory;
    public pl.mrstudios.deathrun.classic.vote.CourseHistory courseHistory(){return courseHistory;}
    public ArenaManager(
            @NotNull Plugin plugin,
            @NotNull Server server,
            @NotNull Configuration configuration,
            @NotNull WinMapManager winMapManager,
            @NotNull RewardService rewardService
    ) {
        this.plugin = plugin;
        this.courseHistory=new pl.mrstudios.deathrun.classic.vote.CourseHistory(plugin.getDataFolder().toPath(),plugin.getLogger());
        this.server = server;
        this.configuration = configuration;
        this.winMapManager = winMapManager;
        this.rewardService = rewardService;
        this.playerSnapshotService = new PlayerSnapshotService(plugin);
        this.sourceOffer = pl.mrstudios.deathrun.plugin.SourceOffer.create(plugin);
    }

    private @Nullable World loadedWorldForMap(@NotNull MapConfiguration.MapDefinition map) {
        if (map.world != null && !map.world.isBlank()) {
            World named = this.server.getWorld(map.world);
            if (named != null)
                return named;
        }
        if (map.arenaWaitingLobbyLocation != null)
            return map.arenaWaitingLobbyLocation.getWorld();
        return null;
    }

    public boolean isDeathRunWorld(@Nullable World world) {
        if (world == null)
            return false;
        String name = world.getName();
        return this.runtimesByMapId.values().stream()
                .anyMatch(rt -> validatedMapIds.contains(rt.mapId()) && name.equalsIgnoreCase(rt.map().world)
                        && allowedBinding(rt.map(),world) && rt.map().arenaWaitingLobbyLocation != null
                        && rt.map().arenaWaitingLobbyLocation.getWorld() == world);
    }

    public boolean hasPendingSnapshot(@NotNull Player player) {
        return this.playerSnapshotService.hasPending(player.getUniqueId());
    }

    public boolean isSnapshotRestoring(Player player) {
        return this.playerSnapshotService.isRestoring(player.getUniqueId());
    }

    public boolean isRecoveryBlocked(Player player) {
        return this.leavingPlayers.contains(player.getUniqueId()) || this.isSnapshotRestoring(player) || (this.playerSnapshotService.ownsState(player.getUniqueId())
                && this.runtimeForPlayer(player) == null
                && (this.signManager == null || !this.signManager.isQueued(player)));
    }

    public boolean isQueuedSnapshot(Player player) {
        return this.signManager != null && this.signManager.isQueued(player);
    }

    public boolean permitsTravel(Player player, @Nullable Location to) {
        ArenaRuntime rt = runtimeForPlayer(player);
        if (rt == null && signManager != null && signManager.isQueued(player))
            rt = runtimeByMapId(signManager.queuedMap(player));
        return rt != null && to != null && to.getWorld() != null
                && to.getWorld().getName().equalsIgnoreCase(rt.map().world);
    }

    public boolean isPendingStateProtected(Player player) {
        return this.isRecoveryBlocked(player) || this.isQueuedSnapshot(player);
    }

    public boolean ensureSnapshot(@NotNull Player player) {
        UUID playerId = player.getUniqueId();
        if (this.leavingPlayers.contains(playerId) || this.preparing.contains(playerId)) return false;

        if (!this.playerSnapshotService.hasPending(playerId))
            return this.playerSnapshotService.capture(player);

        if (this.playerSnapshotService.isCurrentSessionSnapshot(playerId))
            return true;

        // Never reuse a recovery journal left by an older plugin/server session.
        // The player must recover that state first; otherwise DeathRun could clear
        // the player's current inventory while preserving an unrelated stale file.
        this.plugin.getLogger().warning(
                "[DeathRun] Refusing arena entry for " + player.getName()
                        + " because an orphan recovery file is still pending."
        );
        return false;
    }

    public boolean restorePendingSnapshot(@NotNull Player player) {
        if (deferExit(player.getUniqueId()) || this.leavingPlayers.contains(player.getUniqueId())
                || runtimeForPlayer(player) != null) return false;
        // A restored lobby player must not remain eligible for automatic arena admission.
        // Clear queue ownership before restoring, so failures remain recovery-protected.
        if (this.runtimeForPlayer(player) == null)
            this.leaveQueue(player);
        return this.playerSnapshotService.restorePending(player);
    }

    public void initialize() {
        List<Player> queuedPlayers = this.signManager == null
                ? List.of()
                : this.signManager.drainAllQueuedPlayers();

        new ArrayList<>(this.server.getOnlinePlayers()).forEach((player) -> this.leaveCurrentMap(player, false));
        for (Player queuedPlayer : queuedPlayers)
            this.restoreQueuedPlayer(queuedPlayer);

        this.playerMapIndex.clear();

        this.runtimesByMapId.values().forEach((runtime) -> {
            TrapActivationService.resetMap(runtime.mapId(), this.loadedWorldForMap(runtime.map()));
            runtime.service().shutdown();
            this.saveAndReleaseWorld(runtime.map());
        });
        this.runtimesByMapId.clear();
        this.validatedMapIds.clear();

        // Opening the plugin is not an authorization to rebuild existing courtyards or rewrite old signs.
        this.configuration.map().resolvedMaps().forEach(this::loadLegacy);
        courses.values().forEach(this::registerBoundMap);
    }

    // A race track owns a secondary world. Never let a stale map entry change a
    // primary dimension's barriers, mob rules, autosave or cross-game protections.
    private final Map<String,MapConfiguration.MapDefinition> courses=new LinkedHashMap<>();
    private boolean owned(MapConfiguration.MapDefinition m) {
        return m!=null && m.id!=null && courses.get(m.id)==m;
    }
    public boolean legacyArenaWorld(@Nullable World world) {
        if (world == null || !this.server.getWorlds().isEmpty() && this.server.getWorlds().getFirst().equals(world))
            return false;
        var key=world.getKey();
        if (Set.of("skyport","sanjie","sjrun").contains(key.getNamespace())) return false;
        if (Set.of("minecraft:overworld","minecraft:the_nether","minecraft:the_end").contains(key.toString())) return false;
        return legacyName(world.getName());
    }

    private static boolean legacyName(String raw) {
        String name = raw.toLowerCase(Locale.ROOT);
        return !name.startsWith("ctd_") && !name.startsWith("sanjie_") && !name.startsWith("skyport_")
                && !name.startsWith("sjrun_") && !Set.of("towerwars","lucky_pillar","luckypillar").contains(name);
    }

    private boolean allowedBinding(MapConfiguration.MapDefinition map, @Nullable World world) {
        if (owned(map)) return world!=null && world.getKey().equals(pl.mrstudios.deathrun.harbor.KiteWorld.keyOf(map.id))
                && map.arenaWaitingLobbyLocation!=null && world.equals(map.arenaWaitingLobbyLocation.getWorld());
        return legacyArenaWorld(world);
    }

    public void registerCourse(MapConfiguration.MapDefinition map) {
        if (!friends.includes(map.id) || pl.mrstudios.deathrun.harbor.KiteWorld.keyOf(map.id)==null
                || this.configuration.map().getMapById(map.id)!=null
                || courses.containsKey(map.id) || this.runtimesByMapId.containsKey(map.id))
            throw new IllegalStateException("预制地图名已占用或未授权");
        courses.put(map.id,map);
        try {
            if (!isMapConfigured(map) || !registerBoundMap(map))
                throw new IllegalStateException("赛道未通过检查");
        } catch (RuntimeException failure) {
            courses.remove(map.id,map);
            throw failure;
        }
    }

    /** Re-check the complete set before touching any barrier. A world may be unloaded,
     * the editor may have changed the binding, or setup may still be incomplete. */
    boolean barriersAddressable(MapConfiguration.MapDefinition map) {
        if (map == null || map.arenaSetupEnabled || map.world == null || map.world.isBlank()
                || map.arenaStartBarrierBlocks == null || map.arenaStartBarrierBlocks.isEmpty()
                || map.arenaStartBarrierRestoreMaterials == null
                || map.arenaStartBarrierRestoreMaterials.size() != map.arenaStartBarrierBlocks.size()
                || map.arenaStartBarrierRestoreMaterials.stream().anyMatch(Objects::isNull)) return false;
        World w = server.getWorld(map.world);
        return allowedBinding(map, w) && locationBelongsToWorld(map.arenaWaitingLobbyLocation, w)
                && map.arenaStartBarrierBlocks.stream().allMatch(pos -> locationBelongsToWorld(pos, w)
                    && pos.getWorld() == w && pos.getBlockY() >= w.getMinHeight() && pos.getBlockY() < w.getMaxHeight());
    }

    private boolean registerBoundMap(MapConfiguration.MapDefinition map) {
        String id=this.mapId(map);
        if (map.world==null || map.world.isBlank()) return false;
        World world=this.server.getWorld(map.world);
        if (this.runtimesByMapId.containsKey(id) || !allowedBinding(map,world)
                || map.arenaStartBarrierBlocks == null || map.arenaStartBarrierBlocks.stream()
                .anyMatch(pos -> !locationBelongsToWorld(pos,world))) {
            this.plugin.getLogger().warning("[DeathRun] 跳过重复、未加载或指向非赛道世界的地图 " + id);
            return false;
        }
        // Complete validation before constructing a service that restores start barriers.
        this.rememberReadiness(id,map);
        Arena arena = new Arena(this.mapName(map));
        ArenaServiceRunnable service = new ArenaServiceRunnable(arena, map, this, this.winMapManager,
                this.rewardService, this.plugin, this.server, this.configuration);
        service.runTaskTimer(this.plugin, 0, 20);
        this.runtimesByMapId.put(id, new ArenaRuntime(id, map, arena, service));
        this.protectWorld(map);
        return true;
    }

    private void loadLegacy(MapConfiguration.MapDefinition map) {
        if (map.world==null || map.world.isBlank()) return;
        try {
            this.ensureMapWorldBindings(map);
            this.registerBoundMap(map);
        } catch (RuntimeException failure) {
            this.plugin.getLogger().warning("跳过无法载入的旧赛道 " + this.mapId(map) + " (" + failure.getClass().getSimpleName() + ")");
        }
    }

    public void refreshSignLocations() {
        if (this.signManager!=null) this.signManager.loadSigns();
    }

    public void refreshSignLocations(World world) {
        if (this.signManager!=null && this.signManager.hasLocationIn(world)) this.signManager.loadSigns();
    }

    public void setSignManager(
            @NotNull SignManager signManager
    ) {
        this.signManager = signManager;
    }

    boolean registeredConfiguration(MapConfiguration.MapDefinition map) {
        return map != null && validatedMapIds.contains(this.mapId(map));
    }

    private void rememberReadiness(String id, MapConfiguration.MapDefinition map) {
        if (isMapConfigured(map)) validatedMapIds.add(id);
        else validatedMapIds.remove(id);
    }
    /** Read-only advisory state. Admission still validates all map data on the server thread. */
    public boolean registeredReady(ArenaRuntime room) {
        return room != null && validatedMapIds.contains(room.mapId())
                && !room.map().arenaSetupEnabled && !isMapLockedForEditing(room.mapId())
                && this.server.getWorld(room.map().world) != null;
    }
    /** Retain saved training worlds for rollback/admin while publishing only the upgraded edition.
     * Never suppress a working game if either replacement failed validation. */
    public boolean listed(ArenaRuntime room) {
        if(!registeredReady(room))return false;
        if(!"classic26-playtest".equals(room.mapId()))return true;
        return !(courses.containsKey("frost-bells") && courses.containsKey("orrery")
                && registeredReady(runtimeByMapId("frost-bells")) && registeredReady(runtimeByMapId("orrery")));
    }
    /** UI reads must not synchronously pull every control chunk from disk. */
    public boolean selectable(MapConfiguration.MapDefinition map) {
        if (map == null || map.id == null) return false;
        var rt = runtimeByMapId(map.id);
        return rt != null && rt.map()==map && listed(rt)
                && allowedBinding(map, server.getWorld(map.world));
    }
    /** Only actually loaded race tracks can enter join/vote menus. */
    public List<MapConfiguration.MapDefinition> availableMaps() {
        return runtimesByMapId.values().stream().filter(this::listed)
                .map(ArenaRuntime::map).toList();
    }

    public @Nullable MapConfiguration.MapDefinition resolveMap(@Nullable String id) {
        ArenaRuntime loaded = id == null ? null : runtimeByMapId(id);
        return loaded == null ? null : loaded.map();
    }

    public @NotNull Collection<ArenaRuntime> runtimes() {
        return this.runtimesByMapId.values();
    }

    public @Nullable ArenaRuntime runtimeForPlayer(
            @NotNull Player player
    ) {
        String mapId = this.playerMapIndex.get(player.getUniqueId());
        if (mapId == null)
            return null;

        return this.runtimesByMapId.get(mapId);
    }

    public @Nullable ArenaRuntime runtimeByMapId(
            @NotNull String mapId
    ) {
        return this.runtimesByMapId.get(mapId.toLowerCase(Locale.ROOT));
    }

    public boolean isMapLockedForEditing(
            @NotNull String mapId
    ) {
        return this.editLockedMaps.contains(mapId.toLowerCase(Locale.ROOT));
    }

    public boolean isMapLockedForEditing(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        return this.isMapLockedForEditing(this.mapId(map));
    }

    public void setMapEditLocked(
            @NotNull String mapId,
            boolean locked
    ) {
        String normalizedMapId = mapId.toLowerCase(Locale.ROOT);
        if (!locked) {
            this.editLockedMaps.remove(normalizedMapId);
            return;
        }

        this.editLockedMaps.add(normalizedMapId);

        if (this.signManager != null)
            this.signManager.clearQueueForMap(normalizedMapId);

        ArenaRuntime runtime = this.runtimeByMapId(normalizedMapId);
        if (runtime == null)
            return;

        List<Player> players = runtime.arena().getUsers().stream()
                .map(IUser::asBukkit)
                .filter(Objects::nonNull)
                .toList();

        for (Player player : players) {
            this.leaveCurrentMap(player, true);
            player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorMapEditing));
        }
    }

    public @Nullable Location resolveMapLocation(
            @Nullable Location location,
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (location == null)
            return null;

        if (location.getWorld() != null)
            return location;

        if (map.world == null || map.world.isBlank())
            return location;

        World world = this.server.getWorld(map.world);
        if (world == null)
            return location;

        Location clone = location.clone();
        clone.setWorld(world);
        return clone;
    }

    public @Nullable MapConfiguration.MapDefinition mapForPlayer(
            @NotNull Player player
    ) {
        ArenaRuntime runtime = this.runtimeForPlayer(player);
        return runtime == null ? null : runtime.map();
    }

    public @Nullable Arena arenaForPlayer(
            @NotNull Player player
    ) {
        ArenaRuntime runtime = this.runtimeForPlayer(player);
        return runtime == null ? null : runtime.arena();
    }

    public int playersInMap(
            @NotNull String mapId
    ) {
        ArenaRuntime runtime = this.runtimeByMapId(mapId);
        return runtime == null ? 0 : runtime.arena().getUsers().size();
    }

    public void reloadRuntime(
            @NotNull String mapId
    ) {
        String normalizedMapId = mapId.toLowerCase(Locale.ROOT);
        if (courses.containsKey(normalizedMapId)) return;
        ArenaRuntime previous = this.runtimesByMapId.get(normalizedMapId);

        if (previous != null) {
            List<Player> activePlayers = previous.arena().getUsers().stream()
                    .map(IUser::asBukkit)
                    .filter(Objects::nonNull)
                    .toList();

            for (Player player : activePlayers)
                this.leaveCurrentMap(player, false);

            if (this.signManager != null)
                for (Player queuedPlayer : this.signManager.drainQueuedPlayers(normalizedMapId, Integer.MAX_VALUE))
                    this.restoreQueuedPlayer(queuedPlayer);

            TrapActivationService.resetMap(normalizedMapId, this.loadedWorldForMap(previous.map()));
            previous.service().shutdown();
            this.saveAndReleaseWorld(previous.map());
            this.runtimesByMapId.remove(normalizedMapId, previous);
        }

        validatedMapIds.remove(normalizedMapId);
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(normalizedMapId);
        if (map != null) this.loadLegacy(map);
    }

    public @NotNull JoinResult joinMap(
            @NotNull Player player,
            @NotNull String mapId
    ) {
        if (this.isRecoveryBlocked(player))
            return JoinResult.PLAYER_STATE_SAVE_FAILED;

        ArenaRuntime runtime = this.runtimeByMapId(mapId);
        if (runtime == null)
            return JoinResult.MAP_UNAVAILABLE;

        if (this.isMapLockedForEditing(runtime.mapId()))
            return JoinResult.MAP_EDITING;

        if ("classic26-playtest".equals(runtime.mapId()) && !listed(runtime))return JoinResult.MAP_UNAVAILABLE;
        if (draining.contains(runtime.mapId())) return JoinResult.MATCH_IN_PROGRESS;
        if (awaitingCourse(player)) return JoinResult.ALREADY_IN_MAP;
        if (runtime.arena().getGameState() != WAITING && runtime.arena().getGameState() != STARTING)
            return JoinResult.MATCH_IN_PROGRESS;

        ArenaRuntime previousRuntime = this.runtimeForPlayer(player);
        if (previousRuntime != null)
            return JoinResult.ALREADY_IN_MAP;

        int maxPlayers = this.maxPlayers(runtime.map());
        boolean reserved = this.signManager != null && runtime.mapId().equalsIgnoreCase(this.signManager.queuedMap(player));
        int reservedSeats = this.queuedPlayersForMap(runtime.mapId()) - (reserved ? 1 : 0);
        int capacity = maxPlayers - runtime.arena().getUsers().size() - Math.max(reservedSeats,0);
        if (capacity <= loadingPlayers(runtime.mapId())) return JoinResult.MAP_FULL;
        var loading=loaders.get(runtime.mapId());
        if (owned(runtime.map()) && loading!=null && !loading.ready())
            return loading.request(player,capacity);
        if (!this.isMapConfigured(runtime.map())) return JoinResult.MAP_NOT_READY;

        // Keep the existing queue entry until we know its snapshot belongs to us.
        if (!this.ensureSnapshot(player))
            return JoinResult.PLAYER_STATE_SAVE_FAILED;
        if (this.signManager != null)
            this.signManager.leaveQueue(player);

        User user = new User(player);
        runtime.arena().getUsers().add(user);
        this.playerMapIndex.put(player.getUniqueId(), runtime.mapId());

        if (!this.preparePlayerForWaiting(player, runtime.map())) {
            this.leaveCurrentMap(player, false);
            return JoinResult.PLAYER_TELEPORT_FAILED;
        }

        if (runtime.arena().getSidebar() != null)
            runtime.arena().getSidebar().addViewer(player);

        runtime.arena().getUsers().stream()
                .map(IUser::asBukkit)
                .filter(Objects::nonNull)
                .forEach((target) -> target.sendMessage(miniMessage().deserialize(
                        this.configuration.language().chatMessageArenaPlayerJoined
                    .replace("<player>", this.safePlayerName(player))
                                .replace("<currentPlayers>", valueOf(runtime.arena().getUsers().size()))
                                .replace("<maxPlayers>", valueOf(maxPlayers))
                )));

        this.server.getPluginManager().callEvent(new ArenaUserJoinedEvent(user, runtime.arena()));
        return this.runtimeForPlayer(player)==runtime && runtime.arena().getUser(player)==user
                ? JoinResult.JOINED : JoinResult.PLAYER_TELEPORT_FAILED;
    }

    public @NotNull ForceStartResult forceStartMap(
            @NotNull String mapId
    ) {
        ArenaRuntime runtime = this.runtimeByMapId(mapId);
        if (runtime == null)
            return ForceStartResult.MAP_UNAVAILABLE;

        if (runtime.arena().getGameState() == PLAYING || runtime.arena().getGameState() == ENDING)
            return ForceStartResult.MATCH_ALREADY_RUNNING;

        // A sign-queued player may not have been promoted into the arena yet
        // because the 1-second WAITING tick has not run. Promote queued players
        // synchronously so an admin force-start immediately after a join works.
        this.applyQueuedPlayersForMapStart(runtime.mapId());

        if (runtime.arena().getUsers().isEmpty()
                || (friends.includes(runtime.mapId()) && runtime.arena().getUsers().size() < 2))
            return ForceStartResult.NO_PLAYERS;

        return runtime.service().requestForceStart()
                ? ForceStartResult.STARTED
                : ForceStartResult.MATCH_ALREADY_RUNNING;
    }

    public void emergencyAbortMap(
            @NotNull String mapId,
            @NotNull Throwable cause
    ) {
        ArenaRuntime runtime = this.runtimeByMapId(mapId);
        if (runtime == null)
            return;

        this.plugin.getLogger().severe(
                "[DR-START] Emergency abort map=" + runtime.mapId()
                        + " cause=" + cause.getClass().getSimpleName()
                        + ": " + String.valueOf(cause.getMessage())
        );

        List<Player> players = runtime.arena().getUsers().stream()
                .map(IUser::asBukkit)
                .filter(Objects::nonNull)
                .toList();

        for (Player player : players) {
            try {
                this.leaveCurrentMap(player, false);
                if (this.hasPendingSnapshot(player)) {
                    player.sendMessage(miniMessage().deserialize(
                            "<red>[DeathRun]</red> <gray>The match hit an internal error. Recovery is still pending; use <white>/dr recover</white> after the saved world is available."
                    ));
                } else {
                    player.sendMessage(miniMessage().deserialize(
                            "<red>[DeathRun]</red> <gray>The match hit an internal error and your pre-game state was restored. Check latest.log for <white>[DR-START]</white>."
                    ));
                }
            } catch (Throwable restoreFailure) {
                this.plugin.getLogger().log(
                        java.util.logging.Level.SEVERE,
                        "[DR-START] Failed to restore player " + player.getName() + " during emergency abort.",
                        restoreFailure
                );
            }
        }

        try {
            runtime.service().requestStop();
        } catch (Throwable resetFailure) {
            runtime.arena().setGameState(WAITING);
            this.plugin.getLogger().warning("[DR-START] Abort reset failed: "+resetFailure.getMessage());
        }
    }

    private final Set<String> draining = new HashSet<>();

    public @NotNull ForceStopResult forceStopMap(
            @NotNull String mapId
    ) {
        ArenaRuntime runtime = this.runtimeByMapId(mapId);
        if (runtime == null)
            return ForceStopResult.MAP_UNAVAILABLE;

        if (!draining.add(runtime.mapId())) return ForceStopResult.ALREADY_WAITING;
        try {
            return stopAndRestore(runtime);
        } finally {
            draining.remove(runtime.mapId());
        }
    }

    private ForceStopResult stopAndRestore(ArenaRuntime runtime) {
        boolean reserved = loadingPlayers(runtime.mapId())>0;
        if (reserved) loaders.get(runtime.mapId()).stop();
        boolean wasWaiting = runtime.arena().getGameState() == WAITING;
        boolean hadActivePlayers = !runtime.arena().getUsers().isEmpty();
        boolean hadQueuedPlayers = this.signManager != null && this.signManager.queuedPlayersCount(runtime.mapId()) > 0;

        if (!wasWaiting)
            runtime.service().requestStop();
        else
            TrapActivationService.resetMap(runtime.mapId(), this.loadedWorldForMap(runtime.map()));

        List<Player> activePlayers = runtime.arena().getUsers().stream()
                .map(IUser::asBukkit)
                .filter(Objects::nonNull)
                .toList();

        for (Player player : activePlayers) {
            // leaveCurrentMap restores the exact pre-DeathRun state/location.
            this.leaveCurrentMap(player, false);
            player.sendMessage(miniMessage().deserialize(this.configuration.language().commandMessageStopMovedToHub));
        }

        if (this.signManager != null) {
            for (Player queuedPlayer : this.signManager.drainQueuedPlayers(runtime.mapId(), Integer.MAX_VALUE)) {
                this.restoreQueuedPlayer(queuedPlayer);
                queuedPlayer.sendMessage(miniMessage().deserialize(this.configuration.language().commandMessageStopMovedToHub));
            }
        }

        if (wasWaiting && !reserved && !hadActivePlayers && !hadQueuedPlayers)
            return ForceStopResult.ALREADY_WAITING;

        return ForceStopResult.STOPPED;
    }

    public boolean leaveCurrentMap(
            @NotNull Player player,
            boolean notifyArena
    ) {
        UUID playerId = player.getUniqueId();
        for (var loading:loaders.values()) if (loading.cancel(player)) return true;
        if (deferExit(playerId) || !this.leavingPlayers.add(playerId)) return false;
        try {
            // Release ownership before publishing the leave event. Event handlers may
            // request another join, but the transition lock owns the snapshot until restore finishes.
            this.playerMapIndex.remove(playerId);
            boolean removed = false;

            for (ArenaRuntime runtime : new ArrayList<>(this.runtimesByMapId.values())) {
                IUser user = runtime.arena().getUser(player);
                if (user == null)
                    continue;

                runtime.arena().getUsers().remove(user);
                runtime.service().removeBackgroundSongPlayer(player);
                this.winMapManager.reclaimMap(player);

                if (runtime.arena().getSidebar() != null)
                    runtime.arena().getSidebar().removeViewer(player);

                if (notifyArena && (runtime.arena().getGameState() == WAITING || runtime.arena().getGameState() == STARTING)) {
                    int maxPlayers = this.maxPlayers(runtime.map());
                    runtime.arena().getUsers().stream()
                            .map(IUser::asBukkit)
                            .filter(Objects::nonNull)
                            .forEach((target) -> target.sendMessage(miniMessage().deserialize(
                                    this.configuration.language().chatMessageArenaPlayerLeft
                                            .replace("<player>", this.safePlayerName(player))
                                            .replace("<currentPlayers>", valueOf(runtime.arena().getUsers().size()))
                                            .replace("<maxPlayers>", valueOf(maxPlayers))
                            )));
                }

                this.server.getPluginManager().callEvent(new ArenaUserLeftEvent(user, runtime.arena()));
                removed = true;
            }

            if (removed) {
                ClassicStrafeService.clearCooldowns(playerId);
                DeathNavigatorService.clearPlayer(playerId);
                DeathRunDeathService.clearPlayer(playerId);
                TrapActivationService.clearPlayer(playerId);

                this.server.getOnlinePlayers().forEach((onlinePlayer) -> {
                    onlinePlayer.showPlayer(this.plugin, player);
                    player.showPlayer(this.plugin, onlinePlayer);
                });
                if (!this.playerSnapshotService.restore(player))
                    this.plugin.getLogger().warning(
                            "[DeathRun] Player " + player.getName()
                                    + " left the runtime but recovery is still pending."
                    );
            }
            return removed;
        } finally {
            this.leavingPlayers.remove(playerId);
        }
    }

    public boolean leaveQueue(
            @NotNull Player player
    ) {
        if (this.signManager == null)
            return false;

        return this.signManager.leaveQueue(player);
    }

    public int applyQueuedPlayersForMapStart(
            @NotNull String mapId
    ) {
        if (this.signManager == null)
            return 0;

        ArenaRuntime runtime = this.runtimeByMapId(mapId);
        if (runtime == null)
            return 0;

        if (this.isMapLockedForEditing(runtime.mapId()))
            return 0;

        int freeSlots = Math.max(0, this.maxPlayers(runtime.map()) - runtime.arena().getUsers().size());
        if (freeSlots <= 0)
            return 0;

        int added = 0;
        for (Player player : this.signManager.drainQueuedPlayers(runtime.mapId(), freeSlots)) {
            ArenaRuntime previousRuntime = this.runtimeForPlayer(player);
            if (previousRuntime != null)
                continue;

            if (runtime.arena().getUser(player) != null)
                continue;

            if (!this.ensureSnapshot(player))
                continue;

            runtime.arena().getUsers().add(new User(player));
            this.playerMapIndex.put(player.getUniqueId(), runtime.mapId());

            if (!this.preparePlayerForWaiting(player, runtime.map())) {
                this.leaveCurrentMap(player, false);
                continue;
            }

            if (runtime.arena().getSidebar() != null)
                runtime.arena().getSidebar().addViewer(player);

            this.server.getPluginManager().callEvent(new ArenaUserJoinedEvent(
                    Objects.requireNonNull(runtime.arena().getUser(player)),runtime.arena()));
            added++;
        }

        return added;
    }

    public int queuedPlayersForMap(
            @NotNull String mapId
    ) {
        if (this.signManager == null)
            return 0;

        return this.signManager.queuedPlayersCount(mapId);
    }

    public boolean isRunnerRespawning(@NotNull Player player) {
        return this.runnerRespawnTeleports.contains(player.getUniqueId());
    }

    /** Respawn teleports cannot award gates, including when a custom spawn overlaps a gate. */
    public boolean teleportRunnerToCheckpoint(@NotNull Player player, @Nullable Location destination) {
        if (destination == null || destination.getWorld() == null
                || !this.runnerRespawnTeleports.add(player.getUniqueId())) return false;
        Location expected = destination.clone();
        try {
            if (!player.teleport(expected.clone())) return false;
            Location actual = player.getLocation();
            return expected.getWorld().equals(actual.getWorld()) && actual.distanceSquared(expected) <= 1.0;
        } finally {
            this.runnerRespawnTeleports.remove(player.getUniqueId());
        }
    }

    /** Spend one life with the same attribution and debounce as a device hit. */
    public void fellFromCourse(@NotNull Player player, @NotNull World world) {
        ArenaRuntime rt = runtimeForPlayer(player);
        if (rt == null || !owned(rt.map()) || player.getWorld() != world
                || !allowedBinding(rt.map(), world) || this.isRunnerRespawning(player)) return;
        new DeathRunDeathService(this, plugin, server, configuration, winMapManager)
                .killRunner(player, pl.mrstudios.deathrun.classic.death.DeathRunDeathCause.VOID);
    }

    public boolean resumeRunnerAfterVanillaRespawn(@NotNull Player player) {
        ArenaRuntime runtime=this.runtimeForPlayer(player);
        if (runtime==null || runtime.arena().getGameState()!=PLAYING || runtime.service().barrierTimerForDisplay()>0) return false;
        IUser user=runtime.arena().getUser(player);
        if (user==null || user.getRole()!=pl.mrstudios.deathrun.api.arena.user.enums.Role.RUNNER
                || user.isEliminated() || user.getCheckpoint()==null) return false;
        var result=new DeathRunDeathService(this,plugin,server,configuration,winMapManager)
                .killRunner(player,pl.mrstudios.deathrun.classic.death.DeathRunDeathCause.DIRECT_DAMAGE);
        if (result!=null) return true;
        // An intercepted death in the same debounce window already spent its life.
        if (this.runtimeForPlayer(player)!=runtime || runtime.arena().getUser(player)!=user
                || runtime.arena().getGameState()!=PLAYING || user.isEliminated()
                || user.getRole()!=pl.mrstudios.deathrun.api.arena.user.enums.Role.RUNNER) return false;
        Location spawn=user.getCheckpoint().spawn();
        if (!this.teleportRunnerToCheckpoint(player,spawn)
                || this.runtimeForPlayer(player)!=runtime || runtime.arena().getUser(player)!=user) return false;
        player.setVelocity(new org.bukkit.util.Vector()); player.setFallDistance(0);
        return true;
    }

    public void preparePlayerForLobbyTools(
            @NotNull Player player
    ) {
        // Map selector compass intentionally disabled; signs are now primary queue flow.
    }

    private void restoreQueuedPlayer(@NotNull Player player) {
        if (this.hasPendingSnapshot(player)) {
            if (!this.restorePendingSnapshot(player))
                this.plugin.getLogger().warning("[DeathRun] Queued player recovery is still pending for " + player.getName());
            return;
        }

        this.returnPlayerToHub(player);
    }

    public @Nullable Location resolveHubLocation() {
        Location target = this.configuration.plugin().mainHubLocation;
        if (target == null || target.getWorld() == null) {
            List<World> worlds = this.server.getWorlds();
            if (!worlds.isEmpty())
                target = worlds.get(0).getSpawnLocation().toCenterLocation();
        }

        return target;
    }

    public boolean shouldReturnToHubOnJoinOrRespawn(
            @NotNull Player player
    ) {
        ArenaRuntime runtime = this.runtimeForPlayer(player);
        if (runtime != null) {
            if (runtime.arena().getUser(player) == null)
                return true;

            GameState state = runtime.arena().getGameState();
            return state == ENDING || state == WAITING;
        }

        World world = player.getWorld();
        if (world == null)
            return false;

        return this.isDeathRunWorld(world);
    }

    public void recoverPlayerToHubIfNeeded(
            @NotNull Player player,
            boolean notify
    ) {
        if (preparing.contains(player.getUniqueId()) || runtimeForPlayer(player) != null
                || isQueuedSnapshot(player) || this.leavingPlayers.contains(player.getUniqueId())) return;
        if (this.playerSnapshotService.hasPending(player.getUniqueId())) {
            boolean restored = this.restorePendingSnapshot(player);
            if (notify && restored)
                player.sendMessage(miniMessage().deserialize("<gold>[DR]</gold> <gray>已恢复你进入死神跑酷前的状态。"));
            return;
        }

        if (!this.shouldReturnToHubOnJoinOrRespawn(player))
            return;

        this.leaveQueue(player);
        this.leaveCurrentMap(player, false);
        this.returnPlayerToHub(player);
        if (notify)
            player.sendMessage(miniMessage().deserialize("<gold>[DR]</gold> <gray>之前的比赛已经结束，已返回大厅。"));
    }

    public void restoreActivePlayersOnDisable() {
        for (var loading:loaders.values()) loading.stop();
        List<Player> activePlayers = this.runtimesByMapId.values().stream()
                .flatMap(runtime -> runtime.arena().getUsers().stream())
                .map(IUser::asBukkit)
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        for (Player player : activePlayers)
            this.leaveCurrentMap(player, false);

        for (Player online : this.server.getOnlinePlayers())
            this.playerSnapshotService.restorePending(online);

        this.playerMapIndex.clear();
    }

    public void saveLoadedMapWorlds() {
        for (MapConfiguration.MapDefinition map : this.configuration.map().resolvedMaps()) {
            this.saveAndReleaseWorld(map);
            this.protectWorld(map);
        }
    }

    /**
     * Called while the plugin is disabling/removing ownership of map worlds.
     * Autosave must remain enabled after this method returns.
     */
    public void releaseLoadedMapWorlds() {
        for (ArenaRuntime runtime : this.runtimesByMapId.values())
            this.saveAndReleaseWorld(runtime.map());
    }

    private void saveAndReleaseWorld(@NotNull MapConfiguration.MapDefinition map) {
        if (map.world == null || map.world.isBlank())
            return;

        World world = this.server.getWorld(map.world);
        if (!registeredConfiguration(map) || !allowedBinding(map,world) || map.arenaWaitingLobbyLocation==null
                || map.arenaWaitingLobbyLocation.getWorld()!=world) return;
        world.setAutoSave(true);
        if (!owned(map)) world.save();
    }

    private void protectWorld(@NotNull MapConfiguration.MapDefinition map) {
        if (map.world == null || map.world.isBlank())
            return;

        World world = this.server.getWorld(map.world);
        if (registeredConfiguration(map) && allowedBinding(map,world) && map.arenaWaitingLobbyLocation!=null
                && map.arenaWaitingLobbyLocation.getWorld()==world) {
            world.setAutoSave(false);
            pl.mrstudios.deathrun.arena.world.ArenaMobProtection.protect(world);
        }
    }

    /** Travel only. Without a journal we cannot know which items belong to this game. */
    public void returnPlayerToHub(@NotNull Player player) {
        if (runtimeForPlayer(player) != null || hasPendingSnapshot(player)) return;
        Location target = resolveHubLocation();
        if (target != null && target.getWorld() != null && !isDeathRunWorld(target.getWorld()))
            player.teleport(target);
    }

    public @Nullable Arena primaryArena() {
        return this.runtimesByMapId.values().stream()
                .findFirst()
                .map(ArenaRuntime::arena)
                .orElse(null);
    }

    public int maxPlayers(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        int spawnCapacity = map.arenaRunnerSpawnLocations.size() + map.arenaDeathSpawnLocations.size();
        int configuredMax = map.arenaMaxPlayers != null
                ? map.arenaMaxPlayers
                : this.configuration.plugin().arenaMaxPlayers;

        int capacity = Math.max(1, configuredMax <= 0 ? spawnCapacity : configuredMax);
        return friends.includes(map.id) ? Math.min(capacity, 8) : capacity;
    }

    public int requiredDeathSpawnCapacity(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (friends.includes(map.id)) return Friends.deaths(this.maxPlayers(map));
        return ClassicRoleAllocation.deathCount(
                this.maxPlayers(map),
                Math.max(0, this.configuration.plugin().arenaDeathsAmount)
        );
    }

    public int requiredRunnerSpawnCapacity(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        return Math.max(1, this.maxPlayers(map) - this.requiredDeathSpawnCapacity(map));
    }

    public int configuredRequiredPlayersToStart(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (friends.includes(map.id)) return friends.minimum();
        return map.arenaRequiredPlayersToStart != null
                ? map.arenaRequiredPlayersToStart
                : this.configuration.plugin().arenaRequiredPlayersToStart;
    }

    public boolean isMapConfigured(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (map.arenaSetupEnabled
                || map.world == null
                || map.world.isBlank()
                || map.arenaWaitingLobbyLocation == null
                || map.arenaRunnerSpawnLocations == null
                || map.arenaRunnerSpawnLocations.isEmpty()
                || map.arenaDeathSpawnLocations == null
                || map.arenaDeathSpawnLocations.isEmpty()
                || map.arenaCheckpoints == null
                || map.arenaCheckpoints.isEmpty()
                || map.arenaCheckpointPoints == null
                || map.arenaCheckpointPoints.isEmpty()
                || map.arenaTraps == null
                || map.arenaTraps.isEmpty()
                || map.arenaStartBarrierBlocks == null
                || map.arenaStartBarrierBlocks.isEmpty()
                || map.arenaStartBarrierRestoreMaterials == null)
            return false;

        World mapWorld = this.server.getWorld(map.world);
        if (!allowedBinding(map,mapWorld))
            return false;

        if (map.arenaRunnerStartLocation!=null && !this.locationBelongsToWorld(map.arenaRunnerStartLocation,mapWorld)) return false;
        if (!this.locationBelongsToWorld(map.arenaWaitingLobbyLocation, mapWorld))
            return false;

        if (map.arenaRunnerSpawnLocations.size() < this.requiredRunnerSpawnCapacity(map)
                || map.arenaDeathSpawnLocations.size() < this.requiredDeathSpawnCapacity(map))
            return false;

        if (map.arenaRunnerSpawnLocations.stream().anyMatch(location -> !this.locationBelongsToWorld(location, mapWorld))
                || map.arenaDeathSpawnLocations.stream().anyMatch(location -> !this.locationBelongsToWorld(location, mapWorld)))
            return false;

        Set<String> runnerSpawnKeys = map.arenaRunnerSpawnLocations.stream()
                .map(this::locationBlockKey)
                .collect(java.util.stream.Collectors.toSet());
        if (runnerSpawnKeys.size() != map.arenaRunnerSpawnLocations.size())
            return false;

        Set<String> deathSpawnKeys = map.arenaDeathSpawnLocations.stream()
                .map(this::locationBlockKey)
                .collect(java.util.stream.Collectors.toSet());
        if (deathSpawnKeys.size() != map.arenaDeathSpawnLocations.size()
                || deathSpawnKeys.stream().anyMatch(runnerSpawnKeys::contains))
            return false;

        if (map.arenaCheckpoints.stream().anyMatch(checkpoint ->
                checkpoint == null
                        || checkpoint.id() == null
                        || checkpoint.id() <= 0
                        || !this.locationBelongsToWorld(checkpoint.spawn(), mapWorld)
                        || checkpoint.locations() == null
                        || checkpoint.locations().isEmpty()
                        || checkpoint.locations().stream().anyMatch(location -> !this.locationBelongsToWorld(location, mapWorld))))
            return false;

        List<Integer> checkpointIds = map.arenaCheckpoints.stream()
                .map(pl.mrstudios.deathrun.arena.checkpoint.Checkpoint::id)
                .toList();
        if (checkpointIds.stream().distinct().count() != checkpointIds.size())
            return false;

        List<Set<String>> checkpointRegions = map.arenaCheckpoints.stream()
                .map(checkpoint -> checkpoint.locations().stream()
                        .map(this::locationBlockKey)
                        .collect(java.util.stream.Collectors.toSet()))
                .toList();
        if (checkpointRegions.stream().distinct().count() != checkpointRegions.size())
            return false;

        Integer finishId = map.arenaFinishCheckpointId;
        var lastCheckpoint = map.arenaCheckpoints.get(map.arenaCheckpoints.size() - 1);
        if (finishId == null || !Objects.equals(lastCheckpoint.id(), finishId))
            return false;

        if (map.arenaCheckpointPoints.size() != map.arenaCheckpoints.size()
                || map.arenaCheckpointPoints.stream().anyMatch(points -> points == null || points < 0))
            return false;

        int configuredRequired = this.configuredRequiredPlayersToStart(map);
        if (configuredRequired <= 0 || configuredRequired > this.maxPlayers(map))
            return false;

        if (map.arenaTraps.stream().anyMatch(trap ->
                trap == null
                        || !this.locationBelongsToWorld(trap.getButton(), mapWorld)
                        || !trap.getButton().getBlock().getType().name().endsWith("_BUTTON")
                        || trap.getLocations() == null
                        || trap.getLocations().isEmpty()
                        || trap.getLocations().stream().anyMatch(location -> !this.locationBelongsToWorld(location, mapWorld))))
            return false;

        List<String> trapButtonKeys = map.arenaTraps.stream()
                .map(trap -> this.locationBlockKey(trap.getButton()))
                .toList();
        if (trapButtonKeys.stream().distinct().count() != trapButtonKeys.size())
            return false;

        if (map.arenaStartBarrierBlocks.stream().anyMatch(location -> !this.locationBelongsToWorld(location, mapWorld)))
            return false;

        List<String> barrierKeys = map.arenaStartBarrierBlocks.stream()
                .map(this::locationBlockKey)
                .toList();
        if (barrierKeys.stream().distinct().count() != barrierKeys.size())
            return false;

        if (map.arenaStartBarrierRestoreMaterials.size() != map.arenaStartBarrierBlocks.size()
                || map.arenaStartBarrierRestoreMaterials.stream().anyMatch(Objects::isNull))
            return false;

        if (map.teleportPads != null && map.teleportPads.stream().anyMatch(pad ->
                pad == null
                        || !this.locationBelongsToWorld(pad.padLocation(), mapWorld)
                        || !this.locationBelongsToWorld(pad.teleportLocation(), mapWorld)
                        || !pad.padLocation().getBlock().getType().name().endsWith("_PRESSURE_PLATE")
                        || this.locationBlockKey(pad.padLocation()).equals(this.locationBlockKey(pad.teleportLocation()))))
            return false;

        if (map.teleportPads != null) {
            List<String> teleportSourceKeys = map.teleportPads.stream()
                    .map(pad -> this.locationBlockKey(pad.padLocation()))
                    .toList();
            if (teleportSourceKeys.stream().distinct().count() != teleportSourceKeys.size())
                return false;
        }

        return true;
    }

    private @NotNull String locationBlockKey(
            @NotNull Location location
    ) {
        return location.getWorld().getUID()
                + ":" + location.getBlockX()
                + ":" + location.getBlockY()
                + ":" + location.getBlockZ();
    }

    private boolean locationBelongsToWorld(
            @Nullable Location location,
            @NotNull World world
    ) {
        return location != null
                && location.getWorld() != null
                && location.getWorld().getUID().equals(world.getUID());
    }

    public boolean preparePlayerForWaiting(
            @NotNull Player player,
            @NotNull MapConfiguration.MapDefinition map
    ) {
        UUID id = player.getUniqueId();
        if (!player.isOnline() || player.isDead() || leavingPlayers.contains(id)
                || !playerSnapshotService.isCurrentSessionSnapshot(id) || !preparing.add(id))
            return false;
        try {
            return enterWaiting(player, map) && !exitRequested.contains(id)
                    && player.isOnline() && !player.isDead()
                    && playerSnapshotService.isCurrentSessionSnapshot(id) && permitsTravel(player, player.getLocation());
        } catch (RuntimeException failure) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "[DeathRun] Admission interrupted, restoring the saved inventory.", failure);
            return false;
        } finally {
            preparing.remove(id);
            exitRequested.remove(id);
        }
    }

    private boolean enterWaiting(Player player, MapConfiguration.MapDefinition map) {
        Location waitingLobby = map.arenaWaitingLobbyLocation;
        if (waitingLobby == null) return false;
        if (waitingLobby.getWorld() == null) {
            World world = map.world == null ? null : this.server.getWorld(map.world);
            if (world == null) return false;
            waitingLobby = waitingLobby.clone();
            waitingLobby.setWorld(world);
            map.arenaWaitingLobbyLocation = waitingLobby;
        }
        Location expected = owned(map) ?
                pl.mrstudios.deathrun.harbor.KiteCourse.openSpot(waitingLobby.getWorld(),player)
                : waitingLobby.clone();
        if (!permitsTravel(player, expected) || !player.teleport(expected.clone()) || !expected.getWorld().equals(player.getWorld())
                || expected.distanceSquared(player.getLocation()) > 0.25 || !permitsTravel(player, expected)) {
            this.plugin.getLogger().warning("[DeathRun] Waiting teleport rejected for " + player.getName());
            return false;
        }
        if (exitRequested.contains(player.getUniqueId())) return false;
        player.getActivePotionEffects().stream()
                .map(PotionEffect::getType)
                .toList()
                .forEach(player::removePotionEffect);
        if (exitRequested.contains(player.getUniqueId())) return false;

        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[4]);
        player.getInventory().setItemInOffHand(null);
        player.setGameMode(ADVENTURE);
        if (player.getGameMode() != ADVENTURE || exitRequested.contains(player.getUniqueId())) return false;
        player.setFlying(false);
        player.setAllowFlight(false);
        player.setFireTicks(0);
        player.setFreezeTicks(0);
        player.setExhaustion(0.0f);
        player.setWalkSpeed(0.2f);
        player.setFlySpeed(0.1f);
        player.setGlowing(false);
        player.setInvisible(false);
        player.setInvulnerable(false);
        player.setGravity(true);
        player.setCollidable(false);
        player.setLevel(0);
        player.setExp(0.0f);
        player.setTotalExperience(0);
        player.setHealth(Math.min(20.0, player.getMaxHealth()));
        player.setAbsorptionAmount(0.0);
        player.setRemainingAir(player.getMaximumAir());
        player.setVelocity(new org.bukkit.util.Vector());
        player.setFallDistance(0.0f);
        player.setFoodLevel(20);
        player.setSaturation(20.0f);

        player.addPotionEffect(new PotionEffect(SATURATION, MAX_VALUE, 1, false, false, false));
        player.addPotionEffect(new PotionEffect(NIGHT_VISION, MAX_VALUE, 1, false, false, false));

        this.preparePlayerForLobbyTools(player);
        player.getInventory().setItem(8,lobbyBed());
        return true;
    }

    private @NotNull String mapId(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (map.id != null && !map.id.isBlank())
            return map.id.toLowerCase(Locale.ROOT);

        if (map.name == null || map.name.isBlank())
            return "default";

        return map.name.toLowerCase(Locale.ROOT).replace(" ", "-");
    }

    private @NotNull String mapName(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        return (map.name == null || map.name.isBlank()) ? this.mapId(map) : map.name;
    }

    private @NotNull String safePlayerName(
            @NotNull Player player
    ) {
        String stripped = ChatColor.stripColor(player.getDisplayName());
        return stripped == null || stripped.isBlank() ? player.getName() : stripped;
    }

    public void ensureMapWorldBindings(
            @NotNull MapConfiguration.MapDefinition map
        ) {
        // map.yml is deserialized before secondary worlds are necessarily loaded.
        // Load an existing configured map world first so every persisted Location
        // can be rebound before the runtime, barrier reset and traps are created.
        this.ensureConfiguredMapWorldLoaded(map);

        map.arenaWaitingLobbyLocation = this.resolveMapLocation(map.arenaWaitingLobbyLocation, map);
        map.arenaRunnerStartLocation = this.resolveMapLocation(map.arenaRunnerStartLocation, map);

        map.arenaRunnerSpawnLocations = map.arenaRunnerSpawnLocations.stream()
            .map((location) -> this.resolveMapLocation(location, map))
            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        map.arenaDeathSpawnLocations = map.arenaDeathSpawnLocations.stream()
            .map((location) -> this.resolveMapLocation(location, map))
            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
        map.arenaStartBarrierBlocks = map.arenaStartBarrierBlocks.stream()
            .map((location) -> this.resolveMapLocation(location, map))
            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));

        map.arenaCheckpoints = map.arenaCheckpoints.stream()
            .map((checkpoint) -> new pl.mrstudios.deathrun.arena.checkpoint.Checkpoint(
                checkpoint.id(),
                Objects.requireNonNull(this.resolveMapLocation(checkpoint.spawn(), map), "checkpoint spawn"),
                checkpoint.locations().stream()
                    .map((location) -> Objects.requireNonNull(this.resolveMapLocation(location, map), "checkpoint region location"))
                    .toList(),
                checkpoint.name()
            ))
            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));

        map.teleportPads = map.teleportPads.stream()
            .map((pad) -> new TeleportPad(
                Objects.requireNonNull(this.resolveMapLocation(pad.padLocation(), map), "teleport pad location"),
                Objects.requireNonNull(this.resolveMapLocation(pad.teleportLocation(), map), "teleport destination location")
            ))
            .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));

        map.arenaTraps.forEach((trap) -> {
            trap.setButton(Objects.requireNonNull(this.resolveMapLocation(trap.getButton(), map), "trap button"));
            trap.setLocations(trap.getLocations().stream()
                .map((location) -> Objects.requireNonNull(this.resolveMapLocation(location, map), "trap location"))
                .toList());
        });
    }

    private @Nullable World ensureConfiguredMapWorldLoaded(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        return this.loadExistingMapWorld(map.world, "map " + this.mapId(map));
    }

    public @Nullable World loadExistingMapWorld(
            @Nullable String worldName
    ) {
        return this.loadExistingMapWorld(worldName, "map import");
    }

    private @Nullable World loadExistingMapWorld(
            @Nullable String worldName,
            @NotNull String context
    ) {
        if (worldName == null || worldName.isBlank() || worldName.length() > 128
                || worldName.equals(".") || worldName.equals("..") || worldName.indexOf('/') >= 0
                || worldName.indexOf('\\') >= 0 || worldName.indexOf(':') >= 0)
            return null;

        if (!legacyName(worldName)) return null;
        World loaded = this.server.getWorld(worldName);
        if (loaded != null)
            return legacyArenaWorld(loaded) ? loaded : null;

        // Never generate a brand-new world merely because a command or map.yml
        // contains a name. Only WorldCreator-load data that demonstrably exists
        // on disk. Paper 26.2 stores secondary worlds below the primary level's
        // dimensions namespace, while older Bukkit layouts use a top-level
        // world directory.
        java.io.File worldContainer = this.server.getWorldContainer();
        java.io.File legacyWorldFolder = new java.io.File(worldContainer, worldName);

        boolean existingWorldOnDisk = this.looksLikeExistingWorldData(legacyWorldFolder);
        if (!existingWorldOnDisk) {
            for (World primaryCandidate : this.server.getWorlds()) {
                java.io.File modernDimensionFolder = new java.io.File(
                        new java.io.File(worldContainer, primaryCandidate.getName()),
                        "dimensions/minecraft/" + worldName
                );
                if (this.looksLikeExistingWorldData(modernDimensionFolder)) {
                    existingWorldOnDisk = true;
                    break;
                }

                // Also handle servers where getWorldFolder() itself already
                // points at <level>/dimensions/minecraft/overworld.
                java.io.File currentWorldFolder = primaryCandidate.getWorldFolder();
                java.io.File namespaceFolder = currentWorldFolder.getParentFile();
                java.io.File dimensionsFolder = namespaceFolder == null ? null : namespaceFolder.getParentFile();
                if (dimensionsFolder != null
                        && "dimensions".equals(dimensionsFolder.getName())
                        && namespaceFolder != null) {
                    java.io.File siblingDimension = new java.io.File(namespaceFolder, worldName);
                    if (this.looksLikeExistingWorldData(siblingDimension)) {
                        existingWorldOnDisk = true;
                        break;
                    }
                }
            }
        }

        if (!existingWorldOnDisk) {
            this.plugin.getLogger().warning(
                    "[DeathRun] World '" + worldName + "' for " + context
                            + " is not loaded and no existing world data was found on disk."
            );
            return null;
        }

        try {
            World world = this.server.createWorld(new WorldCreator(worldName));
            if (world == null) {
                this.plugin.getLogger().severe(
                        "[DeathRun] Failed to load existing world '" + worldName
                                + "' for " + context + "."
                );
                return null;
            }

            this.plugin.getLogger().info(
                    "[DeathRun] Loaded existing world '" + worldName
                            + "' for " + context + " without generating a missing production map."
            );
            return world;
        } catch (Throwable throwable) {
            this.plugin.getLogger().log(
                    java.util.logging.Level.SEVERE,
                    "[DeathRun] Failed to load existing world '" + worldName
                            + "' for " + context + ".",
                    throwable
            );
            return null;
        }
    }

    private boolean looksLikeExistingWorldData(
            @NotNull java.io.File folder
    ) {
        var path = folder.toPath().toAbsolutePath().normalize();
        try {
            if (!java.nio.file.Files.isDirectory(path,java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    || !path.toRealPath().equals(path)) return false;
            for (String child : List.of("region","entities","poi","level.dat","data"))
                if (java.nio.file.Files.isSymbolicLink(path.resolve(child))) return false;
            return java.nio.file.Files.isRegularFile(path.resolve("level.dat"))
                    || java.nio.file.Files.isDirectory(path.resolve("region"))
                    || java.nio.file.Files.isDirectory(path.resolve("entities"))
                    || java.nio.file.Files.isDirectory(path.resolve("poi"));
        } catch (java.io.IOException ignored) {
            return false;
        }
    }

    private void resetPlayerScoreboard(
            @NotNull Player player
    ) {
        if (Bukkit.getScoreboardManager() == null)
            return;

        player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
    }

    public enum JoinResult {
        JOINED,
        PREPARING,
        ALREADY_IN_MAP,
        PLAYER_STATE_SAVE_FAILED,
        PLAYER_TELEPORT_FAILED,
        MAP_UNAVAILABLE,
        MAP_NOT_READY,
        MAP_FULL,
        MATCH_IN_PROGRESS,
        MAP_EDITING
    }

    public enum ForceStartResult {
        STARTED,
        MAP_UNAVAILABLE,
        NO_PLAYERS,
        MATCH_ALREADY_RUNNING
    }

    public enum ForceStopResult {
        STOPPED,
        MAP_UNAVAILABLE,
        ALREADY_WAITING
    }

    public record ArenaRuntime(
            @NotNull String mapId,
            @NotNull MapConfiguration.MapDefinition map,
            @NotNull Arena arena,
            @NotNull ArenaServiceRunnable service
    ) {}

}
