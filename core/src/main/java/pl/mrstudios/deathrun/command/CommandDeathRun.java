package pl.mrstudios.deathrun.command;

import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.regions.Region;
import dev.rollczi.litecommands.annotations.argument.Arg;
import dev.rollczi.litecommands.annotations.command.Command;
import dev.rollczi.litecommands.annotations.context.Context;
import dev.rollczi.litecommands.annotations.execute.Execute;
import dev.rollczi.litecommands.annotations.permission.Permission;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.lingala.zip4j.ZipFile;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.CommandBlock;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pl.mrstudios.commons.inject.annotation.Inject;
import pl.mrstudios.deathrun.api.arena.trap.ITrap;
import pl.mrstudios.deathrun.api.arena.user.enums.Role;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.arena.checkpoint.Checkpoint;
import pl.mrstudios.deathrun.arena.pad.TeleportPad;
import pl.mrstudios.deathrun.arena.selector.MapSelectorService;
import pl.mrstudios.deathrun.arena.sign.SignManager;
import pl.mrstudios.deathrun.arena.trap.TrapRegistry;
import pl.mrstudios.deathrun.config.Configuration;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import pl.mrstudios.deathrun.classic.playtest.ClassicPlaytestService;
import pl.mrstudios.deathrun.classic.playtest.PlaytestTraceService;
import pl.mrstudios.deathrun.classic.tobee.ToBeeCandidateProfileService;
import pl.mrstudios.deathrun.classic.tobee.ToBeeFingerprintService;
import pl.mrstudios.deathrun.classic.tobee.ToBeeRuntimeAcceptanceService;
import pl.mrstudios.deathrun.classic.tobee.ToBeeReadinessService;
import pl.mrstudios.deathrun.classic.vote.ClassicVoteService;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.sk89q.worldedit.bukkit.BukkitAdapter.adapt;
import static java.lang.String.join;
import static java.util.Objects.requireNonNull;
import static java.nio.file.Files.createDirectories;
import static java.nio.file.Files.deleteIfExists;
import static java.nio.file.Files.exists;
import static java.nio.file.Paths.get;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.util.Collections.emptyList;
import static java.util.Optional.ofNullable;
import static java.util.stream.Stream.of;
import static net.kyori.adventure.text.minimessage.MiniMessage.miniMessage;
import static org.apache.commons.io.FileUtils.deleteDirectory;
import static org.bukkit.Material.*;
import static pl.mrstudios.deathrun.api.arena.user.enums.Role.DEATH;
import static pl.mrstudios.deathrun.api.arena.user.enums.Role.RUNNER;

@Command(
    name = "dr",
    aliases = { "deathrun" }
) @SuppressWarnings("unused")
public class CommandDeathRun {

    private static final String PREFIX = "<gold>[DR]</gold> ";

    private final Plugin plugin;
    private final WorldEdit worldEdit;

    private final TrapRegistry  trapRegistry;
    private final ArenaManager arenaManager;
    private final MapSelectorService mapSelectorService;
    private final ClassicVoteService classicVoteService;
    private final PlaytestTraceService playtestTraceService;
    private final SignManager signManager;
    private final Configuration configuration;
    private final Map<UUID, String> setupMapSelection = new HashMap<>();
    private final Set<UUID> setupEditModePlayers = new HashSet<>();
    private final Map<UUID, Integer> checkpointListTokens = new HashMap<>();
    private final Map<UUID, Integer> trapListTokens = new HashMap<>();

    @Inject
    public CommandDeathRun(
            @NotNull Plugin plugin,
            @NotNull WorldEdit worldEdit,
            @NotNull TrapRegistry trapRegistry,
            @NotNull ArenaManager arenaManager,
            @NotNull MapSelectorService mapSelectorService,
            @NotNull ClassicVoteService classicVoteService,
            @NotNull PlaytestTraceService playtestTraceService,
                @NotNull SignManager signManager,
            @NotNull Configuration configuration
    ) {
        this.plugin = plugin;
        this.worldEdit = worldEdit;
        this.trapRegistry = trapRegistry;
        this.arenaManager = arenaManager;
        this.mapSelectorService = mapSelectorService;
        this.classicVoteService = classicVoteService;
        this.playtestTraceService = playtestTraceService;
        this.signManager = signManager;
        this.configuration = configuration;
    }

    @Execute
    public void noArguments(
            @Context Player player
    ) {
        String content = java.lang.String.join("<br>", this.configuration.language().commandHelpMainLines)
            .replace("<version>", this.plugin.getDescription().getVersion());
        this.message(player, content);
    }

    @Execute(name = "source")
    public void correspondingSource(@Context Player player) {
        player.openBook(arenaManager.sourceOffer());
    }

    @Execute(name = "playtest create")
    @Permission("mrstudios.command.deathrun.setup")
    public void createClassicPlaytest(@Context CommandSender sender) {
        Player actor = sender instanceof Player player ? player : null;
        ClassicPlaytestService.Result result = new ClassicPlaytestService(
                this.plugin, this.configuration, this.arenaManager
        ).create(actor);

        if (!result.success()) {
            this.message(sender, PREFIX + "<red>Playtest arena creation failed: <white>" + result.message());
            return;
        }

        this.message(sender, PREFIX + "<green>Classic26 engineering playtest arena is ready.");
        this.message(sender, PREFIX + "<gray>Join with <white>/dr join classic26-playtest</white>.");
        this.message(sender, PREFIX + "<gray>Use <white>/dr start classic26-playtest</white> to force-start a joined test session.");
    }

    @Execute(name = "playtest verify")
    @Permission("mrstudios.command.deathrun.setup")
    public void verifyClassicPlaytest(@Context CommandSender sender) {
        ClassicPlaytestService.Result result = new ClassicPlaytestService(
                this.plugin, this.configuration, this.arenaManager
        ).verify();

        if (!result.success()) {
            this.message(sender, PREFIX + "<red>Classic26 playtest verification failed: <white>" + result.message());
            return;
        }

        this.message(sender, PREFIX + "<green>Classic26 playtest verification passed.");
    }

    @Execute(name = "tobee bootstrap")
    @Permission("mrstudios.command.deathrun.setup")
    public void bootstrapToBeeCandidate(@Context Player player) {
        ToBeeCandidateProfileService.Result result = new ToBeeCandidateProfileService(
                this.configuration, this.arenaManager
        ).bootstrap(player.getWorld());

        if (!result.success()) {
            this.message(player, PREFIX + "<red>To Bee candidate bootstrap failed: <white>" + result.message());
            if (!result.details().isEmpty())
                this.message(player, PREFIX + "<gray>" + String.join(", ", result.details()));
            return;
        }

        this.message(player, PREFIX + "<green>To Bee archive-backed candidate profile created.");
        this.message(player, PREFIX + "<yellow>Safety lock remains enabled; this is not promoted as an exact Hive server config.");
        this.message(player, PREFIX + "<gray>Remaining blockers: <white>" + String.join(", ", result.details()));
        this.message(player, PREFIX + "<gray>Inspect with <white>/dr map manifest to-bee-or-not-to-bee</white> and <white>/dr map check to-bee-or-not-to-bee</white>.");
    }

    @Execute(name = "tobee bootstrap")
    @Permission("mrstudios.command.deathrun.setup")
    public void bootstrapToBeeCandidateWorld(
            @Context CommandSender sender,
            @Arg("world") String worldName
    ) {
        World world = this.arenaManager.loadExistingMapWorld(worldName);
        if (world == null) {
            this.message(sender, PREFIX + "<red>To Bee bootstrap could not load existing world <white>"
                    + this.safe(worldName) + "<red>.");
            return;
        }

        ToBeeCandidateProfileService.Result result = new ToBeeCandidateProfileService(
                this.configuration, this.arenaManager
        ).bootstrap(world);

        if (!result.success()) {
            this.message(sender, PREFIX + "<red>To Bee candidate bootstrap failed: <white>" + result.message());
            if (!result.details().isEmpty())
                this.message(sender, PREFIX + "<gray>" + String.join(", ", result.details()));
            return;
        }

        this.message(sender, PREFIX + "<green>To Bee archive-backed candidate profile created.");
        this.message(sender, PREFIX + "<yellow>Safety lock remains enabled until normal map promotion preflight passes.");
        this.message(sender, PREFIX + "<gray>Remaining fidelity notes: <white>" + String.join(", ", result.details()));
    }

    @Execute(name = "tobee repair")
    @Permission("mrstudios.command.deathrun.setup")
    public void repairToBeeSpawns(@Context CommandSender sender, @Arg("world") String worldName) {
        World world = this.arenaManager.loadExistingMapWorld(worldName);
        if (world == null) {
            this.message(sender, PREFIX + "<red>无法加载地图世界，请检查世界文件夹。");
            return;
        }
        try {
            Path mapFile = this.plugin.getDataFolder().toPath().resolve("map.yml");
            Path previous = mapFile.resolveSibling("map.yml.before-spawn-fix.bak");
            if (java.nio.file.Files.exists(mapFile) && !java.nio.file.Files.exists(previous))
                java.nio.file.Files.copy(mapFile, previous);
        } catch (java.io.IOException exception) {
            this.message(sender, PREFIX + "<red>无法备份旧地图配置，出生点修复尚未执行。");
            return;
        }
        ToBeeCandidateProfileService.Result result = new ToBeeCandidateProfileService(this.configuration, this.arenaManager).repairSpawns(world);
        this.message(sender, PREFIX + (result.success()
                ? "<green>出生点已修复：20 个跑酷者位置、2 个死神位置；地图名称和检查点已汉化。"
                : "<red>修复失败：请先退出所有玩家并停止比赛，检查控制通道是否被改动。"));
        if (!result.success())
            this.message(sender, PREFIX + "<gray>" + result.message() + " " + String.join(", ", result.details()));
    }

    @Execute(name = "tobee verify")
    @Permission("mrstudios.command.deathrun.setup")
    public void verifyToBeeCandidate(@Context Player player) {
        ToBeeCandidateProfileService.Result result = new ToBeeCandidateProfileService(
                this.configuration, this.arenaManager
        ).verify(player.getWorld());

        if (!result.success()) {
            this.message(player, PREFIX + "<red>To Bee candidate verification failed: <white>" + result.message());
            if (!result.details().isEmpty())
                this.message(player, PREFIX + "<gray>" + String.join(", ", result.details()));
            return;
        }

        this.message(player, PREFIX + "<green>To Bee archive signature and candidate profile verified.");
        this.message(player, PREFIX + "<gray>Still intentionally unresolved: <white>" + String.join(", ", result.details()));
    }

    @Execute(name = "tobee verify")
    @Permission("mrstudios.command.deathrun.setup")
    public void verifyToBeeCandidateWorld(
            @Context CommandSender sender,
            @Arg("world") String worldName
    ) {
        World world = this.plugin.getServer().getWorld(worldName);
        if (world == null)
            world = this.arenaManager.loadExistingMapWorld(worldName);
        if (world == null) {
            this.message(sender, PREFIX + "<red>To Bee verification could not load existing world <white>"
                    + this.safe(worldName) + "<red>.");
            return;
        }

        ToBeeCandidateProfileService.Result result = new ToBeeCandidateProfileService(
                this.configuration, this.arenaManager
        ).verify(world);

        if (!result.success()) {
            this.message(sender, PREFIX + "<red>To Bee candidate verification failed: <white>" + result.message());
            if (!result.details().isEmpty())
                this.message(sender, PREFIX + "<gray>" + String.join(", ", result.details()));
            return;
        }

        this.message(sender, PREFIX + "<green>To Bee archive signature and candidate profile verified.");
        this.message(sender, PREFIX + "<gray>Fidelity notes: <white>" + String.join(", ", result.details()));
    }

    @Execute(name = "tobee runtimecheck")
    @Permission("mrstudios.command.deathrun.setup")
    public void runtimeCheckToBee(
            @Context CommandSender sender,
            @Arg("world") String worldName
    ) {
        World world = this.plugin.getServer().getWorld(worldName);
        if (world == null)
            world = this.arenaManager.loadExistingMapWorld(worldName);
        if (world == null) {
            this.message(sender, PREFIX + "<red>To Bee runtime check could not load world <white>"
                    + this.safe(worldName) + "<red>.");
            return;
        }

        ToBeeRuntimeAcceptanceService.StartResult started = new ToBeeRuntimeAcceptanceService(
                this.plugin, this.arenaManager
        ).start(world, result -> {
            if (result.success()) {
                this.message(sender, PREFIX + "<green>To Bee runtime lifecycle check PASS: <white>"
                        + result.trapsTested() + "/23 traps"
                        + " <gray>| block=<white>" + result.mutationAssertions()
                        + " <gray>| entity=<white>" + result.entityAssertions());
                return;
            }

            this.message(sender, PREFIX + "<red>To Bee runtime lifecycle check FAIL: <white>"
                    + result.trapsTested() + " traps tested"
                    + " <gray>| issues=<white>" + result.issues().size());
            for (String issue : result.issues().stream().limit(12).toList())
                this.message(sender, PREFIX + "<gray>" + this.safe(issue));
        });

        if (!started.started()) {
            this.message(sender, PREFIX + "<red>To Bee runtime lifecycle check did not start: <white>"
                    + this.safe(started.message()));
            return;
        }

        this.message(sender, PREFIX + "<yellow>To Bee runtime lifecycle check started; map is temporarily edit-locked.");
    }

    @Execute(name = "tobee fingerprint")
    @Permission("mrstudios.command.deathrun.setup")
    public void fingerprintToBee(
            @Context CommandSender sender,
            @Arg("world") String worldName
    ) {
        World world = this.plugin.getServer().getWorld(worldName);
        if (world == null) {
            this.message(sender, PREFIX + "<red>To Bee fingerprint world is not loaded: <white>"
                    + this.safe(worldName));
            return;
        }

        ToBeeFingerprintService.Result result = new ToBeeFingerprintService(this.arenaManager).fingerprint(world);
        if (!result.success()) {
            this.message(sender, PREFIX + "<red>To Bee configuration fingerprint FAIL: <white>"
                    + String.join(", ", result.issues()));
            return;
        }

        this.message(sender, PREFIX + "<green>To Bee configuration fingerprint PASS"
                + " <gray>| fingerprint=<white>" + result.fingerprint()
                + " <gray>| canonicalBytes=<white>" + result.canonicalBytes());
    }

    @Execute(name = "tobee readiness")
    @Permission("mrstudios.command.deathrun.setup")
    public void readinessToBee(
            @Context CommandSender sender,
            @Arg("world") String worldName
    ) {
        World world = this.plugin.getServer().getWorld(worldName);
        if (world == null) {
            this.message(sender, PREFIX + "<red>To Bee readiness world is not loaded: <white>"
                    + this.safe(worldName));
            return;
        }

        ToBeeReadinessService.Result result = new ToBeeReadinessService(this.arenaManager).check(world);
        if (!result.success()) {
            this.message(sender, PREFIX + "<red>To Bee production readiness FAIL: <white>"
                    + result.issues().size() + " issues");
            for (String issue : result.issues().stream().limit(16).toList())
                this.message(sender, PREFIX + "<gray>" + this.safe(issue));
            return;
        }

        this.message(sender, PREFIX + "<green>To Bee production readiness PASS"
                + " <gray>| barriers=<white>" + result.restoredBarriers()
                + " <gray>| trapEntities=<white>" + result.trapEntities()
                + " <gray>| traps=<white>23");
    }

    @Execute(name = "vote")
    @Permission("mrstudios.command.deathrun.join")
    public void vote(@Context Player player) {
        this.classicVoteService.open(player);
    }

    @Execute(name = "vote leave")
    @Permission("mrstudios.command.deathrun.join")
    public void leaveVote(@Context Player player) {
        this.classicVoteService.leave(player, true);
    }

    @Execute(name = "maps")
        @Permission("mrstudios.command.deathrun.join")
    public void maps(
            @Context Player player
    ) {
        this.mapSelectorService.open(player);
    }

    @Execute(name = "join")
    @Permission("mrstudios.command.deathrun.join")
    public void join(
            @Context Player player,
            @Arg("map") String mapId
    ) {
        this.joinPlayerToMap(player, mapId, null);
    }

    @Execute(name = "join")
    @Permission("mrstudios.command.deathrun.join.others")
    public void join(
            @Context CommandSender sender,
            @Arg("map") String mapId,
            @Arg("player") Player target
    ) {
        this.joinPlayerToMap(target, mapId, sender);
    }

    @Execute(name = "join")
    @Permission("mrstudios.command.deathrun.join.others")
    public void joinPlayerMapOrder(
            @Context CommandSender sender,
            @Arg("player") Player target,
            @Arg("map") String mapId
    ) {
        this.joinPlayerToMap(target, mapId, sender);
    }

    @Execute(name = "start")
    @Permission("mrstudios.command.deathrun.start")
    public void startCurrent(
            @Context Player player
    ) {
        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeForPlayer(player);
        if (runtime == null) {
            this.message(player, this.configuration.language().commandMessageStartNoCurrentMap);
            return;
        }

        this.handleForceStartResult(player, runtime.mapId(), this.arenaManager.forceStartMap(runtime.mapId()));
    }

    @Execute(name = "start")
    @Permission("mrstudios.command.deathrun.start")
    public void startMap(
            @Context CommandSender sender,
            @Arg("map") String mapId
    ) {
        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeByMapId(mapId);
        this.plugin.getLogger().info(
                "[DR-START] command sender=" + sender.getName()
                        + " map=" + mapId
                        + " runtime=" + (runtime != null)
                        + " users=" + (runtime == null ? -1 : runtime.arena().getUsers().size())
                        + " state=" + (runtime == null ? "UNAVAILABLE" : runtime.arena().getGameState())
        );
        this.handleForceStartResult(sender, mapId, this.arenaManager.forceStartMap(mapId));
    }

    @Execute(name = "stop")
    @Permission("mrstudios.command.deathrun.stop")
    public void stopCurrent(
            @Context Player player
    ) {
        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeForPlayer(player);
        if (runtime == null) {
            this.message(player, this.configuration.language().commandMessageStopNoCurrentMap);
            return;
        }

        this.handleForceStopResult(player, runtime.mapId(), this.arenaManager.forceStopMap(runtime.mapId()));
    }

    @Execute(name = "stop")
    @Permission("mrstudios.command.deathrun.stop")
    public void stopMap(
            @Context CommandSender sender,
            @Arg("map") String mapId
    ) {
        this.handleForceStopResult(sender, mapId, this.arenaManager.forceStopMap(mapId));
    }

    @Execute(name = "reload")
    @Permission("mrstudios.command.deathrun.reload")
    public void reload(
            @Context CommandSender sender
    ) {
        try {
            this.classicVoteService.shutdown();
            this.configuration.plugin().load(false);
            this.configuration.language().load(false);
            pl.mrstudios.deathrun.config.ConfigurationFactory.prepareLanguage(this.configuration.language());
            this.configuration.map().load(false);
            this.configuration.map().ensureMapsMutable();

            this.arenaManager.initialize();
            this.arenaManager.refreshSignLocations();
            this.message(sender, this.configuration.language().commandMessageReloadSuccess);
        } catch (Exception exception) {
            this.message(sender, this.configuration.language().commandMessageReloadFailed
                    .replace("<reason>", requireNonNull(exception.getMessage(), "unknown")));
        }
    }

    @Execute(name = "recover")
    @Permission("mrstudios.command.deathrun.leave")
    public void recover(
            @Context Player player
    ) {
        if (this.arenaManager.runtimeForPlayer(player) != null) {
            this.message(player, this.configuration.language().commandMessageRecoverInMatch);
            return;
        }

        if (!this.arenaManager.hasPendingSnapshot(player)) {
            this.message(player, this.configuration.language().commandMessageRecoverNone);
            return;
        }

        this.signManager.leaveQueue(player);
        if (this.arenaManager.restorePendingSnapshot(player))
            this.message(player, this.configuration.language().commandMessageRecoverSuccess);
        else
            this.message(player, this.configuration.language().commandMessageRecoverFailed);
    }

    @Execute(name = "leave")
    @Permission("mrstudios.command.deathrun.leave")
    public void leave(
            @Context Player player
    ) {
        this.classicVoteService.leave(player, false);
        boolean leftMap = this.arenaManager.leaveCurrentMap(player, true);
        boolean leftQueue = this.signManager.leaveQueue(player);
        if (!leftMap && !leftQueue && !this.arenaManager.hasPendingSnapshot(player))
            return;

        if (!leftMap) {
            if (this.arenaManager.hasPendingSnapshot(player)) {
                if (!this.arenaManager.restorePendingSnapshot(player)) {
                    this.message(player, this.configuration.language().commandMessageRecoverFailed);
                    return;
                }
            } else {
                this.arenaManager.returnPlayerToHub(player);
            }
        }
        if (leftMap && this.arenaManager.hasPendingSnapshot(player)) {
            this.message(player, this.configuration.language().chatMessageLeavePending);
            return;
        }

        this.message(player, leftQueue && !leftMap
                ? this.configuration.language().chatMessageLeaveQueue
                : this.configuration.language().chatMessageLeaveRestored);
    }

    /* Setup Command */
    @Execute(name = "setup")
    @Permission("mrstudios.command.deathrun.setup")
    public void noArgumentsSetup(
            @Context Player player
    ) {
        this.message(player, PREFIX + "<gray>Setup command is now action-only. Use setup subcommands directly.");
        this.message(player, PREFIX + "<gray>Example: <white>/dr map list</white>");
    }

    @Execute(name = "help")
    @Permission("mrstudios.command.deathrun.setup")
    public void helpSetup(
            @Context Player player
    ) {
        this.sendSetupHelpPage(player, 1);
    }

    @Execute(name = "help")
    @Permission("mrstudios.command.deathrun.setup")
    public void helpSetupPage(
            @Context Player player,
            @Arg("page") int page
    ) {
        this.sendSetupHelpPage(player, page);
    }

    @Execute(name = "map list")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsList(
            @Context Player player
    ) {
        this.configuration.map().ensureMapsMutable();
        List<MapConfiguration.MapDefinition> maps = this.configuration.map().resolvedMaps();
        if (maps.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageSetupMapListEmpty);
            return;
        }

        this.message(player, "<gold>[DR]</gold> <gray>Configured maps:");
        for (MapConfiguration.MapDefinition map : maps) {
            this.message(player, this.configuration.language().commandMessageSetupMapListLine
                    .replace("<id>", this.safe(map.id))
                    .replace("<name>", this.safe(map.name))
                    .replace("<world>", this.safe(map.world))
                    .replace("<state>", map.arenaSetupEnabled
                            ? this.configuration.language().commandMessageSetupMapStateEnabled
                            : this.configuration.language().commandMessageSetupMapStateDisabled));
        }
    }

    @Execute(name = "map profile classic")
    @Permission("mrstudios.command.deathrun.setup")
    public void applyClassicBaseProfile(
            @Context Player player,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        map.arenaMaxPlayers = 22;
        map.arenaRequiredPlayersToStart = 11;

        this.configuration.map().save();
        this.arenaManager.reloadRuntime(map.id);

        this.message(player, this.configuration.language().commandMessageClassicProfileApplied
                .replace("<profile>", "Classic26 Base")
                .replace("<map>", this.safe(map.id)));
    }

    @Execute(name = "map profile interstellar")
    @Permission("mrstudios.command.deathrun.setup")
    public void applyInterstellarProfile(
            @Context Player player,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        if (map.arenaCheckpoints.size() != 8) {
            this.message(player, this.configuration.language().commandMessageClassicProfileCheckpointCount
                    .replace("<profile>", "Interstellar")
                    .replace("<required>", "8")
                    .replace("<actual>", String.valueOf(map.arenaCheckpoints.size())));
            return;
        }

        map.creator = "Dlimit";
        map.arenaCheckpointPoints = new ArrayList<>(List.of(3, 7, 10, 13, 16, 20, 23, 26));
        map.arenaFinishCheckpointId = map.arenaCheckpoints.get(7).id();
        map.arenaMaxPlayers = 22;
        map.arenaRequiredPlayersToStart = 11;

        this.configuration.map().save();
        this.arenaManager.reloadRuntime(map.id);

        this.message(player, this.configuration.language().commandMessageClassicProfileApplied
                .replace("<profile>", "Interstellar")
                .replace("<map>", this.safe(map.id)));
    }

    @Execute(name = "map creator")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapCreator(
            @Context Player player,
            @Arg("id") String id,
            @Arg("creator") String creator
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String safeCreator = creator == null ? "" : creator.trim().replace("<", "").replace(">", "");
        if (safeCreator.isBlank())
            safeCreator = "Unknown";

        map.creator = safeCreator;
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageMapCreatorSet
                .replace("<map>", this.safe(map.id))
                .replace("<creator>", this.safe(safeCreator)));
    }

    @Execute(name = "map edit")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsUse(
            @Context Player player,
            @Arg("id") String id
    ) {
        if (this.setupEditModePlayers.contains(player.getUniqueId())) {
            this.message(player, this.configuration.language().commandMessageSetupEditModeAlreadyActive);
            return;
        }

        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String normalizedMapId = this.configuration.map().normalizedMapId(map.id);
        if (this.arenaManager.isMapLockedForEditing(normalizedMapId)) {
            this.message(player, this.configuration.language().mapSelectorMapEditing);
            return;
        }

        this.arenaManager.ensureMapWorldBindings(map);

        Location target = this.arenaManager.resolveMapLocation(this.setupTeleportTarget(player, map), map);
        if (target != null && target.getWorld() == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapWorldUnavailable
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", this.safe(map.world)));
            return;
        }

        this.setupMapSelection.put(player.getUniqueId(), normalizedMapId);
        this.setupEditModePlayers.add(player.getUniqueId());
        this.arenaManager.setMapEditLocked(normalizedMapId, true);

        if (target != null)
            player.teleport(target);

        this.message(player, this.configuration.language().commandMessageSetupMapSelected.replace("<map>", map.id));
        this.message(player, this.configuration.language().commandMessageSetupEditModeEntered.replace("<map>", this.safe(map.id)));
    }

    @Execute(name = "map create")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsCreate(
            @Context Player player,
            @Arg("id") String id,
            @Arg("world") String worldName
    ) {
        this.configuration.map().ensureMapsMutable();
        String normalized = this.configuration.map().normalizedMapId(id);
        if (this.configuration.map().getMapById(normalized) != null) {
            this.message(player, this.configuration.language().commandMessageSetupMapAlreadyExists.replace("<map>", normalized));
            return;
        }

        World world = this.plugin.getServer().getWorld(worldName);
        if (world == null)
            world = this.arenaManager.loadExistingMapWorld(worldName);

        if (!this.arenaManager.legacyArenaWorld(world)
                || this.arenaManager.runtimeByMapId(normalized) != null) {
            this.message(player, this.configuration.language().commandMessageSetupMapInvalidWorld.replace("<world>", worldName));
            return;
        }

        MapConfiguration.MapDefinition map = new MapConfiguration.MapDefinition();
        map.id = normalized;
        map.name = id;
        map.world = world.getName();
        map.arenaSetupEnabled = true;

        this.configuration.map().maps.add(map);
        this.setupMapSelection.put(player.getUniqueId(), map.id);
        this.configuration.map().save();
        this.arenaManager.reloadRuntime(map.id);

        this.message(player, this.configuration.language().commandMessageSetupMapCreated
                .replace("<map>", map.id)
                .replace("<world>", map.world));
    }

    @Execute(name = "map delete")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsDelete(
            @Context Player player,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        if (this.configuration.map().maps.size() <= 1) {
            this.message(player, this.configuration.language().commandMessageSetupMapDeleteLastBlocked);
            return;
        }

        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        this.configuration.map().maps.removeIf((candidate) -> this.configuration.map().normalizedMapId(candidate.id).equals(this.configuration.map().normalizedMapId(map.id)));
        this.setupMapSelection.values().removeIf((selected) -> this.configuration.map().normalizedMapId(selected).equals(this.configuration.map().normalizedMapId(map.id)));
        this.configuration.map().save();
        this.arenaManager.initialize();

        this.message(player, this.configuration.language().commandMessageSetupMapDeleted.replace("<map>", map.id));
    }

    @Execute(name = "map enable")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsEnable(
            @Context Player player,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        map.arenaSetupEnabled = true;
        this.setupMapSelection.put(player.getUniqueId(), this.configuration.map().normalizedMapId(map.id));
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageSetupMapEnabled.replace("<map>", map.id));
        this.message(player, this.configuration.language().commandMessageSetupMapSelected.replace("<map>", map.id));
    }

    @Execute(name = "map disable")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsDisable(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        List<String> issues = this.mapPromotionIssues(map, true);
        if (!issues.isEmpty()) {
            this.message(sender, this.configuration.language().commandMessageSetupMapPreflightFailed
                    .replace("<map>", this.safe(map.id))
                    .replace("<issues>", String.join(", ", issues)));
            return;
        }

        map.arenaSetupEnabled = false;
        this.configuration.map().save();
        this.message(sender, this.configuration.language().commandMessageSetupMapPreflightPassed.replace("<map>", this.safe(map.id)));
        this.message(sender, this.configuration.language().commandMessageSetupMapDisabled.replace("<map>", map.id));
    }

    @Execute(name = "map restore")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsRestore(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        if (this.arenaManager.playersInMap(map.id) > 0) {
            this.message(sender, this.configuration.language().commandMessageSetupMapRestorePlayersPresent);
            return;
        }

        String worldName = map.world;
        if (worldName == null || worldName.isBlank()) {
            this.message(sender, this.configuration.language().commandMessageSetupMapRestoreWorldMissing.replace("<world>", "unknown"));
            return;
        }

        Path backupZip = get(this.plugin.getDataFolder().toString(), "backup", worldName + ".zip");
        if (!exists(backupZip)) {
            this.message(sender, this.configuration.language().commandMessageSetupMapRestoreMissingBackup.replace("<world>", worldName));
            return;
        }

        pl.mrstudios.deathrun.util.WorldRestoreTransaction restore = null;
        boolean unloaded = false;
        boolean lockedBefore = this.arenaManager.isMapLockedForEditing(id);
        boolean rollbackFailed = false;
        try {
            World loadedWorld = this.plugin.getServer().getWorld(worldName);
            if (loadedWorld == null) {
                this.arenaManager.ensureMapWorldBindings(map);
                loadedWorld = this.plugin.getServer().getWorld(worldName);
            }
            if (loadedWorld == null) {
                this.message(sender, this.configuration.language().commandMessageSetupMapRestoreLoadFailed.replace("<world>", worldName));
                return;
            }

            var runtime = this.arenaManager.runtimeByMapId(id);
            if (!this.arenaManager.legacyArenaWorld(loadedWorld)
                    || !loadedWorld.getPlayers().isEmpty() || runtime == null
                    || runtime.arena().getGameState() != pl.mrstudios.deathrun.api.arena.enums.GameState.WAITING)
                throw new IllegalStateException("地图必须处于等待状态，且世界内没有玩家。");

            // Backups are created from World#getWorldFolder(). On Paper 26.2
            // this can be <level>/dimensions/<namespace>/<key>, not the old
            // server-root/<worldName> layout. Restore next to the exact folder
            // returned by the loaded world so legacy and 26.2 layouts both work.
            Path worldFolder = loadedWorld.getWorldFolder().toPath().toAbsolutePath().normalize();
            restore = pl.mrstudios.deathrun.util.WorldRestoreTransaction.prepare(backupZip, worldFolder);
            this.arenaManager.setMapEditLocked(id, true);
            loadedWorld.save();

            if (!this.plugin.getServer().unloadWorld(loadedWorld, false)) {
                this.message(sender, this.configuration.language().commandMessageSetupMapRestoreUnloadFailed.replace("<world>", worldName));
                return;
            }
            unloaded = true;

            restore.install();

            World restoredWorld = this.plugin.getServer().createWorld(new WorldCreator(worldName));
            if (restoredWorld == null) {
                throw new IllegalStateException("恢复后的世界无法加载：" + worldName);
            }

            this.rebindMapWorldReferences(map, restoredWorld);
            this.configuration.map().save();
            this.arenaManager.reloadRuntime(map.id);
            restore.commit();
            this.plugin.getLogger().info("[DeathRun] Previous world retained at " + restore.previousWorld());

            this.message(sender, this.configuration.language().commandMessageSetupMapRestoreSuccess
                    .replace("<map>", map.id)
                    .replace("<world>", worldName));
        } catch (Exception exception) {
            if (unloaded && restore != null) {
                try {
                    World replacement = this.plugin.getServer().getWorld(worldName);
                    if (replacement != null && !this.plugin.getServer().unloadWorld(replacement, false))
                        throw new IllegalStateException("无法卸载失败的替换世界，旧世界副本保留在 " + restore.previousWorld());
                    restore.rollback();
                    World original = this.plugin.getServer().createWorld(new WorldCreator(worldName));
                    if (original == null) throw new IllegalStateException("旧世界已恢复到磁盘，但重新加载失败。");
                    this.rebindMapWorldReferences(map, original);
                    this.configuration.map().save();
                    this.arenaManager.reloadRuntime(map.id);
                } catch (Exception rollbackFailure) {
                    exception.addSuppressed(rollbackFailure);
                    this.plugin.getLogger().log(java.util.logging.Level.SEVERE, "[DeathRun] World restore rollback failed", rollbackFailure);
                    // Do not move directories while a replacement is still loaded.
                    restore = null;
                    rollbackFailed = true;
                }
            }
            this.message(sender, this.configuration.language().commandMessageSetupMapRestoreFailed
                    .replace("<reason>", requireNonNull(exception.getMessage(), "unknown")));
        } finally {
            if (restore != null) {
                try { restore.close(); }
                catch (Exception cleanupFailure) { this.plugin.getLogger().log(java.util.logging.Level.WARNING, "[DeathRun] Restore staging cleanup failed", cleanupFailure); }
            }
            this.arenaManager.setMapEditLocked(id, lockedBefore || rollbackFailed);
        }
    }

    @Execute(name = "map check")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsCheck(
            @Context CommandSender sender
    ) {
        this.configuration.map().ensureMapsMutable();
        this.message(sender, this.configuration.language().commandMessageSetupMapCheckHeader);

        boolean hasIssues = false;
        for (MapConfiguration.MapDefinition map : this.configuration.map().resolvedMaps()) {
            List<String> issues = this.mapIssues(map);
            if (issues.isEmpty()) {
                this.message(sender, this.configuration.language().commandMessageSetupMapCheckEntryOk
                        .replace("<map>", this.safe(map.id)));
                continue;
            }

            hasIssues = true;
            this.message(sender, this.configuration.language().commandMessageSetupMapCheckEntryIssues
                    .replace("<map>", this.safe(map.id))
                    .replace("<issues>", String.join(", ", issues)));
        }

        if (!hasIssues)
            this.message(sender, this.configuration.language().commandMessageSetupMapCheckNoIssues);
    }

    @Execute(name = "map check")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsCheckSingle(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        this.message(sender, this.configuration.language().commandMessageSetupMapCheckHeader);
        List<String> issues = this.mapIssues(map);
        if (issues.isEmpty()) {
            this.message(sender, this.configuration.language().commandMessageSetupMapCheckEntryOk
                    .replace("<map>", this.safe(map.id)));
            this.message(sender, this.configuration.language().commandMessageSetupMapCheckNoIssues);
            return;
        }

        this.message(sender, this.configuration.language().commandMessageSetupMapCheckEntryIssues
                .replace("<map>", this.safe(map.id))
                .replace("<issues>", String.join(", ", issues)));
    }

    @Execute(name = "map manifest")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapManifest(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        if (map.world != null && !map.world.isBlank())
            this.arenaManager.loadExistingMapWorld(map.world);

        try {
            this.arenaManager.ensureMapWorldBindings(map);
        } catch (RuntimeException exception) {
            this.message(sender, PREFIX + "<yellow>Manifest warning: some persisted locations could not be rebound: <white>"
                    + this.safe(exception.getMessage()));
        }

        int maxPlayers = this.arenaManager.maxPlayers(map);
        int requiredPlayers = this.arenaManager.configuredRequiredPlayersToStart(map);
        this.message(sender, PREFIX + "<gold>Map manifest <white>" + this.safe(map.id));
        this.message(sender, PREFIX + "<gray>name=<white>" + this.safe(map.name)
                + " <gray>creator=<white>" + this.safe(map.creator)
                + " <gray>world=<white>" + this.safe(map.world));
        this.message(sender, PREFIX + "<gray>setup=<white>" + map.arenaSetupEnabled
                + " <gray>max=<white>" + maxPlayers
                + " <gray>required=<white>" + requiredPlayers
                + " <gray>finishCp=<white>" + String.valueOf(map.arenaFinishCheckpointId));
        this.message(sender, PREFIX + "<gray>waiting=<white>" + this.locationSummary(map.arenaWaitingLobbyLocation));

        this.message(sender, PREFIX + "<gray>runnerSpawns=<white>" + map.arenaRunnerSpawnLocations.size());
        for (int i = 0; i < map.arenaRunnerSpawnLocations.size(); i++)
            this.message(sender, PREFIX + "<gray>runner#" + (i + 1) + "=<white>"
                    + this.locationSummary(map.arenaRunnerSpawnLocations.get(i)));

        this.message(sender, PREFIX + "<gray>deathSpawns=<white>" + map.arenaDeathSpawnLocations.size());
        for (int i = 0; i < map.arenaDeathSpawnLocations.size(); i++)
            this.message(sender, PREFIX + "<gray>death#" + (i + 1) + "=<white>"
                    + this.locationSummary(map.arenaDeathSpawnLocations.get(i)));

        this.message(sender, PREFIX + "<gray>checkpoints=<white>" + map.arenaCheckpoints.size());
        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            Checkpoint checkpoint = map.arenaCheckpoints.get(i);
            int points = i < map.arenaCheckpointPoints.size() ? map.arenaCheckpointPoints.get(i) : 0;
            boolean finish = map.arenaFinishCheckpointId != null
                    && map.arenaFinishCheckpointId.equals(checkpoint.id());
            this.message(sender, PREFIX + "<gray>cp#" + (i + 1)
                    + " <gray>id=<white>" + checkpoint.id()
                    + " <gray>name=<white>" + this.safe(checkpoint.name())
                    + " <gray>points=<white>" + points
                    + " <gray>finish=<white>" + finish
                    + " <gray>spawn=<white>" + this.locationSummary(checkpoint.spawn())
                    + " <gray>region=<white>" + this.regionSummary(checkpoint.locations()));
        }

        this.message(sender, PREFIX + "<gray>traps=<white>" + map.arenaTraps.size());
        for (int i = 0; i < map.arenaTraps.size(); i++) {
            ITrap trap = map.arenaTraps.get(i);
            String type = trap == null ? "null" : trap.getClass().getSimpleName();
            Location button = trap == null ? null : trap.getButton();
            List<Location> targets = trap == null || trap.getLocations() == null ? List.of() : trap.getLocations();
            this.message(sender, PREFIX + "<gray>trap#" + (i + 1)
                    + " <gray>type=<white>" + type
                    + " <gray>button=<white>" + this.locationSummary(button)
                    + " <gray>targets=<white>" + this.regionSummary(targets));
        }

        this.message(sender, PREFIX + "<gray>barrier=<white>" + this.regionSummary(map.arenaStartBarrierBlocks));
        this.message(sender, PREFIX + "<gray>teleportPads=<white>" + map.teleportPads.size());
        for (int i = 0; i < map.teleportPads.size(); i++) {
            TeleportPad pad = map.teleportPads.get(i);
            this.message(sender, PREFIX + "<gray>teleport#" + (i + 1)
                    + " <gray>source=<white>" + this.locationSummary(pad.padLocation())
                    + " <gray>destination=<white>" + this.locationSummary(pad.teleportLocation()));
        }

        List<String> issues = this.mapIssues(map);
        this.message(sender, PREFIX + "<gray>preflight=<white>"
                + (issues.isEmpty() ? "healthy" : String.join(", ", issues)));
        this.message(sender, PREFIX + "<green>Map manifest complete: <white>" + this.safe(map.id));
    }

    @Execute(name = "map legacyscan")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapLegacyScan(
            @Context Player player
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        try {
            LocalSession session = this.worldEdit.getSessionManager().findByName(player.getName());
            if (session == null) {
                this.message(player, PREFIX + "<red>No WorldEdit session was found. Make a selection first.");
                return;
            }

            com.sk89q.worldedit.world.World selectionWorld = session.getSelectionWorld();
            if (selectionWorld == null || !selectionWorld.getName().equals(player.getWorld().getName())) {
                this.message(player, PREFIX + "<red>Your WorldEdit selection must be in the current map world.");
                return;
            }

            Region region = session.getSelection(selectionWorld);
            long volume = region.getVolume();
            final long maxVolume = 250_000L;
            if (volume <= 0L) {
                this.message(player, PREFIX + "<red>Select a non-empty WorldEdit region first.");
                return;
            }
            if (volume > maxVolume) {
                this.message(player, PREFIX + "<red>Legacy scan selection is too large: <white>"
                        + volume + "<red> blocks. Maximum is <white>" + maxVolume
                        + "<red>. Scan the route in smaller sections.");
                return;
            }

            int buttonCount = 0;
            int pressurePlateCount = 0;
            int commandBlockCount = 0;
            int portalCount = 0;
            final int detailLimit = 128;
            List<String> details = new ArrayList<>();
            List<String> reportLines = new ArrayList<>();
            reportLines.add("DeathRun Classic26 legacy map scan");
            reportLines.add("map=" + this.safe(map.id));
            reportLines.add("world=" + player.getWorld().getName());
            reportLines.add("volume=" + volume);
            reportLines.add("min=" + region.getMinimumPoint());
            reportLines.add("max=" + region.getMaximumPoint());
            reportLines.add("");

            for (com.sk89q.worldedit.math.BlockVector3 vector : region) {
                Block block = player.getWorld().getBlockAt(vector.x(), vector.y(), vector.z());
                Material material = block.getType();

                if (this.isSupportedTrapButton(block)) {
                    buttonCount++;
                    String line = "BUTTON " + this.blockSummary(block);
                    reportLines.add(line);
                    if (details.size() < detailLimit)
                        details.add(line);
                }

                if (material.name().endsWith("_PRESSURE_PLATE")) {
                    pressurePlateCount++;
                    String line = "PRESSURE_PLATE " + this.blockSummary(block);
                    reportLines.add(line);
                    if (details.size() < detailLimit)
                        details.add(line);
                }

                if (material == COMMAND_BLOCK
                        || material == CHAIN_COMMAND_BLOCK
                        || material == REPEATING_COMMAND_BLOCK) {
                    commandBlockCount++;
                    String rawCommand = "";
                    if (block.getState() instanceof CommandBlock commandBlock)
                        rawCommand = commandBlock.getCommand();

                    String reportLine = "COMMAND_BLOCK " + this.blockSummary(block)
                            + " cmd=" + this.legacyReportText(rawCommand);
                    reportLines.add(reportLine);
                    if (details.size() < detailLimit) {
                        details.add("COMMAND_BLOCK " + this.blockSummary(block)
                                + " cmd=" + this.legacyScanText(rawCommand));
                    }
                }

                if (material == NETHER_PORTAL
                        || material == END_PORTAL
                        || material == END_PORTAL_FRAME
                        || material == END_GATEWAY) {
                    portalCount++;
                    String line = "PORTAL " + this.blockSummary(block);
                    reportLines.add(line);
                    if (details.size() < detailLimit)
                        details.add(line);
                }
            }

            reportLines.add("");
            reportLines.add("summary buttons=" + buttonCount
                    + " pressurePlates=" + pressurePlateCount
                    + " commandBlocks=" + commandBlockCount
                    + " portals=" + portalCount);

            Path researchDirectory = get(this.plugin.getDataFolder().toString(), "research");
            createDirectories(researchDirectory);
            String reportFileName = this.configuration.map().normalizedMapId(this.safe(map.id))
                    + "-legacy-scan.txt";
            Path reportPath = researchDirectory.resolve(reportFileName);
            java.nio.file.Files.writeString(reportPath, String.join(System.lineSeparator(), reportLines));

            this.message(player, PREFIX + "<gold>Legacy scan <white>" + this.safe(map.id)
                    + " <gray>| volume=<white>" + volume
                    + " <gray>| buttons=<white>" + buttonCount
                    + " <gray>| plates=<white>" + pressurePlateCount
                    + " <gray>| commandBlocks=<white>" + commandBlockCount
                    + " <gray>| portals=<white>" + portalCount);

            for (String detail : details)
                this.message(player, PREFIX + "<gray>" + detail);

            int totalCandidates = buttonCount + pressurePlateCount + commandBlockCount + portalCount;
            if (totalCandidates > details.size()) {
                this.message(player, PREFIX + "<yellow>Detailed output capped at <white>"
                        + detailLimit + "<yellow> entries; <white>"
                        + (totalCandidates - details.size()) + "<yellow> more candidates were counted.");
            }

            this.message(player, PREFIX + "<green>Legacy scan complete. Full report: <white>"
                    + reportPath.toString()
                    + "<green>. Use candidates only after verifying them against the original/recreated route.");
        } catch (Exception exception) {
            this.message(player, PREFIX + "<red>Legacy scan failed: <white>"
                    + this.legacyScanText(exception.getMessage()));
        }
    }

    @Execute(name = "map legacyfilescan")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapLegacyFileScan(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        World world = map.world == null || map.world.isBlank()
                ? null
                : this.plugin.getServer().getWorld(map.world);
        if (world == null && map.world != null && !map.world.isBlank())
            world = this.arenaManager.loadExistingMapWorld(map.world);

        if (world == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapWorldUnavailable
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", this.safe(map.world)));
            return;
        }

        try {
            List<Path> datapackRoots = this.legacyDatapackRoots(world);
            if (datapackRoots.isEmpty()) {
                this.message(sender, PREFIX + "<yellow>No datapacks directory was found for map <white>"
                        + this.safe(map.id)
                        + "<yellow>. The world may not include legacy datapack logic.");
                return;
            }

            final int maxFunctionFiles = 2_000;
            final long maxTextBytes = 8L * 1024L * 1024L;
            int functionFiles = 0;
            int relevantCommands = 0;
            long textBytes = 0L;
            boolean truncated = false;

            List<String> reportLines = new ArrayList<>();
            reportLines.add("DeathRun Classic26 legacy datapack scan");
            reportLines.add("map=" + this.safe(map.id));
            reportLines.add("world=" + world.getName());
            reportLines.add("worldFolder=" + world.getWorldFolder().getAbsolutePath());
            reportLines.add("datapackRoots=" + datapackRoots);
            reportLines.add("");

            outer:
            for (Path datapackRoot : datapackRoots) {
                reportLines.add("## DATAPACK_ROOT " + datapackRoot);
                List<Path> files;
                try (java.util.stream.Stream<Path> stream = java.nio.file.Files.walk(datapackRoot)) {
                    files = stream
                            .filter(java.nio.file.Files::isRegularFile)
                            .sorted()
                            .limit(10_000)
                            .toList();
                }

                for (Path source : files) {
                    String fileName = source.getFileName().toString().toLowerCase(java.util.Locale.ROOT);

                    if (fileName.endsWith(".mcfunction")) {
                        if (functionFiles >= maxFunctionFiles || textBytes >= maxTextBytes) {
                            truncated = true;
                            break outer;
                        }

                        byte[] bytes = java.nio.file.Files.readAllBytes(source);
                        if (bytes.length > 1024 * 1024) {
                            reportLines.add("SKIP_OVERSIZE " + source + " bytes=" + bytes.length);
                            continue;
                        }

                        functionFiles++;
                        textBytes += bytes.length;
                        String content = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                        relevantCommands += this.appendLegacyFunctionCommands(
                                reportLines,
                                datapackRoot.relativize(source).toString(),
                                content
                        );
                        continue;
                    }

                    if (!fileName.endsWith(".zip"))
                        continue;

                    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(source.toFile())) {
                        java.util.Enumeration<? extends java.util.zip.ZipEntry> entries = zip.entries();
                        while (entries.hasMoreElements()) {
                            java.util.zip.ZipEntry entry = entries.nextElement();
                            if (entry.isDirectory()
                                    || !entry.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".mcfunction"))
                                continue;

                            if (functionFiles >= maxFunctionFiles || textBytes >= maxTextBytes) {
                                truncated = true;
                                break outer;
                            }

                            long declaredSize = entry.getSize();
                            if (declaredSize > 1024 * 1024) {
                                reportLines.add("SKIP_OVERSIZE " + source.getFileName()
                                        + "!/" + entry.getName()
                                        + " bytes=" + declaredSize);
                                continue;
                            }

                            byte[] bytes;
                            try (java.io.InputStream input = zip.getInputStream(entry)) {
                                bytes = input.readNBytes(1024 * 1024 + 1);
                            }
                            if (bytes.length > 1024 * 1024) {
                                reportLines.add("SKIP_OVERSIZE " + source.getFileName()
                                        + "!/" + entry.getName()
                                        + " bytes>1048576");
                                continue;
                            }

                            functionFiles++;
                            textBytes += bytes.length;
                            String content = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                            relevantCommands += this.appendLegacyFunctionCommands(
                                    reportLines,
                                    datapackRoot.relativize(source).toString() + "!/" + entry.getName(),
                                    content
                            );
                        }
                    } catch (java.util.zip.ZipException exception) {
                        reportLines.add("SKIP_BAD_ZIP " + source + " reason=" + this.legacyReportText(exception.getMessage()));
                    }
                }
            }

            reportLines.add("");
            reportLines.add("summary functionFiles=" + functionFiles
                    + " relevantCommands=" + relevantCommands
                    + " textBytes=" + textBytes
                    + " truncated=" + truncated);

            Path researchDirectory = get(this.plugin.getDataFolder().toString(), "research");
            createDirectories(researchDirectory);
            String reportFileName = this.configuration.map().normalizedMapId(this.safe(map.id))
                    + "-legacy-functions.txt";
            Path reportPath = researchDirectory.resolve(reportFileName);
            java.nio.file.Files.writeString(
                    reportPath,
                    String.join(System.lineSeparator(), reportLines),
                    java.nio.charset.StandardCharsets.UTF_8
            );

            this.message(sender, PREFIX + "<green>Legacy datapack scan complete for <white>"
                    + this.safe(map.id)
                    + "<green>: functionFiles=<white>" + functionFiles
                    + "<green>, relevantCommands=<white>" + relevantCommands
                    + "<green>, truncated=<white>" + truncated
                    + "<green>. Full report: <white>" + reportPath);
        } catch (Exception exception) {
            this.message(sender, PREFIX + "<red>Legacy datapack scan failed: <white>"
                    + this.legacyScanText(exception.getMessage()));
        }
    }

    @Execute(name = "map trace start")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapTraceStart(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String mapId = this.configuration.map().normalizedMapId(map.id);
        try {
            Path path = this.playtestTraceService.start(mapId);
            ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeByMapId(mapId);
            if (runtime != null) {
                this.playtestTraceService.record(
                        mapId,
                        "SESSION_SNAPSHOT",
                        "state=" + runtime.arena().getGameState()
                                + " users=" + runtime.arena().getUsers().size()
                                + " queued=" + this.arenaManager.queuedPlayersForMap(mapId)
                                + " elapsed=" + runtime.arena().getElapsedTime()
                                + " remaining=" + runtime.arena().getRemainingTime()
                );
            }
            this.message(sender, PREFIX + "<green>Trace started for <white>" + mapId
                    + "<green>. Report: <white>" + path);
        } catch (Exception exception) {
            this.message(sender, PREFIX + "<red>Unable to start trace: <white>" + this.safe(exception.getMessage()));
        }
    }

    @Execute(name = "map trace stop")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapTraceStop(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String mapId = this.configuration.map().normalizedMapId(map.id);
        PlaytestTraceService.TraceStatus status = this.playtestTraceService.stop(mapId);
        this.message(sender, PREFIX + "<green>Trace stopped for <white>" + mapId
                + "<green>. lines=<white>" + status.lines()
                + "<green> report=<white>" + status.path());
    }

    @Execute(name = "map trace acceptance")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapTraceAcceptance(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String mapId = this.configuration.map().normalizedMapId(map.id);
        List<Integer> expectedCheckpointIds = map.arenaCheckpoints.stream()
                .filter(Objects::nonNull)
                .map(Checkpoint::id)
                .filter(Objects::nonNull)
                .toList();

        try {
            var result = this.playtestTraceService.acceptance(
                    mapId,
                    expectedCheckpointIds,
                    map.arenaTraps.size()
            );
            this.message(sender, PREFIX + (result.complete() ? "<green>" : "<yellow>")
                    + "Acceptance <white>" + mapId
                    + (result.complete() ? "<green>: PASS" : "<yellow>: INCOMPLETE"));

            for (var check : result.checks()) {
                this.message(sender, PREFIX
                        + (check.passed() ? "<green>PASS" : "<red>MISS")
                        + " <white>" + this.safe(check.key())
                        + " <gray>· " + this.safe(check.detail()));
            }
        } catch (Exception exception) {
            this.message(sender, PREFIX + "<red>Unable to analyze trace: <white>"
                    + this.safe(exception.getMessage()));
        }
    }

    @Execute(name = "map trace rules")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapTraceRules(@Context CommandSender sender, @Arg("id") String id) {
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String mapId = this.configuration.map().normalizedMapId(map.id);
        List<Integer> checkpointIds = map.arenaCheckpoints.stream()
                .map(Checkpoint::id).toList();
        Integer finishId = map.arenaFinishCheckpointId;
        if (finishId == null && !checkpointIds.isEmpty())
            finishId = checkpointIds.get(checkpointIds.size() - 1);
        try {
            var result = this.playtestTraceService.rules(mapId, checkpointIds, map.arenaCheckpointPoints, finishId);
            this.message(sender, PREFIX + (result.complete() ? "<green>" : "<yellow>")
                    + "Rules <white>" + mapId + (result.complete() ? "<green>: PASS" : "<yellow>: INCOMPLETE"));
            for (var check : result.checks())
                this.message(sender, PREFIX + (check.passed() ? "<green>PASS" : "<red>MISS")
                        + " <white>" + this.safe(check.key()) + " <gray>· " + this.safe(check.detail()));
        } catch (Exception exception) {
            this.message(sender, PREFIX + "<red>Unable to analyze rules: <white>" + this.safe(exception.getMessage()));
        }
    }

    @Execute(name = "map trace status")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapTraceStatus(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String mapId = this.configuration.map().normalizedMapId(map.id);
        PlaytestTraceService.TraceStatus status = this.playtestTraceService.status(mapId);
        this.message(sender, PREFIX + "<gold>Trace <white>" + mapId
                + " <gray>| enabled=<white>" + status.enabled()
                + " <gray>| lines=<white>" + status.lines()
                + " <gray>| report=<white>" + status.path());
    }

    @Execute(name = "map trace clear")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapTraceClear(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        String mapId = this.configuration.map().normalizedMapId(map.id);
        try {
            PlaytestTraceService.TraceStatus status = this.playtestTraceService.clear(mapId);
            this.message(sender, PREFIX + "<green>Trace cleared for <white>" + mapId
                    + "<green>. report=<white>" + status.path());
        } catch (Exception exception) {
            this.message(sender, PREFIX + "<red>Unable to clear trace: <white>" + this.safe(exception.getMessage()));
        }
    }

    @Execute(name = "map session")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapSession(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeByMapId(
                this.configuration.map().normalizedMapId(map.id)
        );
        if (runtime == null) {
            this.message(sender, PREFIX + "<yellow>Session <white>" + this.safe(map.id)
                    + "<yellow>: runtime unavailable"
                    + " <gray>| configured=<white>" + this.arenaManager.isMapConfigured(map)
                    + " <gray>| editLocked=<white>" + this.arenaManager.isMapLockedForEditing(map));
            return;
        }

        int queued = this.arenaManager.queuedPlayersForMap(runtime.mapId());
        this.message(sender, PREFIX + "<gold>Session <white>" + this.safe(runtime.mapId())
                + " <gray>| state=<white>" + runtime.arena().getGameState()
                + " <gray>| users=<white>" + runtime.arena().getUsers().size()
                + " <gray>| queued=<white>" + queued
                + " <gray>| elapsed=<white>" + runtime.arena().getElapsedTime()
                + " <gray>| remaining=<white>" + runtime.arena().getRemainingTime()
                + " <gray>| finished=<white>" + runtime.arena().getFinishedRuns());

        this.message(sender, PREFIX + "<gray>timers"
                + " <gray>| starting=<white>" + runtime.service().startingTimerForDisplay()
                + " <gray>| barrier=<white>" + runtime.service().barrierTimerForDisplay()
                + " <gray>| required=<white>" + runtime.service().requiredPlayersToStartForDisplay()
                + " <gray>| max=<white>" + this.arenaManager.maxPlayers(map)
                + " <gray>| editLocked=<white>" + this.arenaManager.isMapLockedForEditing(map));

        if (runtime.arena().getUsers().isEmpty()) {
            this.message(sender, PREFIX + "<gray>No active players in this session.");
            return;
        }

        for (var user : runtime.arena().getUsers()) {
            Player player = user.asBukkit();
            String checkpoint = user.getCheckpoint() == null
                    ? "-"
                    : String.valueOf(user.getCheckpoint().id());
            String location = player == null ? "offline" : this.locationSummary(player.getLocation());

            this.message(sender, PREFIX + "<gray>player=<white>" + this.safe(user.getName())
                    + " <gray>| role=<white>" + user.getRole()
                    + " <gray>| lives=<white>" + user.getLives()
                    + " <gray>| deaths=<white>" + user.getDeaths()
                    + " <gray>| points=<white>" + user.getRoundPoints()
                    + " <gray>| cp=<white>" + checkpoint
                    + " <gray>| eliminated=<white>" + user.isEliminated()
                    + " <gray>| online=<white>" + (player != null)
                    + " <gray>| snapshotPending=<white>" + (player != null && this.arenaManager.hasPendingSnapshot(player))
                    + " <gray>| loc=<white>" + location);
        }
    }

    @Execute(name = "map status")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsStatus(
            @Context Player player
    ) {
        this.configuration.map().ensureMapsMutable();
        this.message(player, this.configuration.language().commandMessageSetupMapStatusHeader);

        for (MapConfiguration.MapDefinition map : this.configuration.map().resolvedMaps())
            this.sendMapStatus(player, map, false);
    }

    @Execute(name = "map status")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsStatusSingle(
            @Context Player player,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        this.message(player, this.configuration.language().commandMessageSetupMapStatusHeader);
        this.sendMapStatus(player, map, true);
    }

    @Execute(name = "map fixbarrier")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsFixBarrier(
            @Context Player player,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        if (map.arenaStartBarrierBlocks.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageSetupMapFixBarrierNoBarrier.replace("<map>", map.id));
            return;
        }

        map.arenaStartBarrierRestoreMaterials = map.arenaStartBarrierBlocks.stream()
                .map((location) -> location.getBlock().getType())
                .toList();
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageSetupMapFixBarrierSuccess.replace("<map>", map.id));
    }

    @Execute(name = "map backup")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsBackup(
            @Context CommandSender sender,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        if (this.arenaManager.playersInMap(map.id) > 0) {
            this.message(sender, this.configuration.language().commandMessageSetupMapBackupPlayersPresent);
            return;
        }

        String worldName = map.world;
        if (worldName == null || worldName.isBlank()) {
            this.message(sender, this.configuration.language().commandMessageSetupMapRestoreWorldMissing.replace("<world>", "unknown"));
            return;
        }

        World world = this.plugin.getServer().getWorld(worldName);
        if (world == null) {
            this.message(sender, this.configuration.language().commandMessageSetupMapBackupWorldMissing.replace("<world>", worldName));
            return;
        }

        try {
            this.refreshWorldBackup(map, world);
            this.message(sender, this.configuration.language().commandMessageSetupMapBackupSuccess
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", worldName));
        } catch (Exception exception) {
            this.message(sender, this.configuration.language().commandMessageSetupMapBackupFailed
                    .replace("<reason>", requireNonNull(exception.getMessage(), "unknown")));
        }
    }

    @Execute(name = "map autofix")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupMapsAutofix(
            @Context Player player,
            @Arg("id") String id
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(id);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", id));
            return;
        }

        if (this.arenaManager.playersInMap(map.id) > 0) {
            this.message(player, this.configuration.language().commandMessageSetupMapBackupPlayersPresent);
            return;
        }

        List<String> actions = new ArrayList<>();
        boolean configChanged = false;

        if (this.rebuildBarrierSnapshot(map)) {
            actions.add("barrier-snapshot-refreshed");
            configChanged = true;
        } else {
            actions.add("barrier-snapshot-skipped(no-barrier)");
        }

        String worldName = map.world;
        if (worldName != null && !worldName.isBlank()) {
            World world = this.plugin.getServer().getWorld(worldName);
            if (world != null) {
                try {
                    this.refreshWorldBackup(map, world);
                    actions.add("backup-refreshed");
                } catch (Exception exception) {
                    this.message(player, this.configuration.language().commandMessageSetupMapBackupFailed
                            .replace("<reason>", requireNonNull(exception.getMessage(), "unknown")));
                    return;
                }
            } else {
                actions.add("backup-skipped(world-not-loaded)");
            }
        } else {
            actions.add("backup-skipped(world-not-set)");
        }

        if (configChanged)
            this.configuration.map().save();

        if (actions.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageSetupMapAutofixNoChanges
                    .replace("<map>", this.safe(map.id)));
            return;
        }

        this.message(player, this.configuration.language().commandMessageSetupMapAutofixApplied
                .replace("<map>", this.safe(map.id))
                .replace("<actions>", String.join(", ", actions)));
    }

    @Execute(name = "cp add")
    @Permission("mrstudios.command.deathrun.setup")
    public void addCheckpoint(
            @Context Player player
    ) {

        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        this.ensureMutableSetupCollections(map);

        List<Location> selectedLocations = this.locations(player);
        if (selectedLocations.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageCheckpointAreaEmpty);
            return;
        }

        int checkpointId = map.arenaCheckpoints.size();
        checkpointId = checkpointId + 1;
        map.arenaCheckpoints.add(
            new Checkpoint(checkpointId, player.getLocation().clone(), selectedLocations, "")
        );
        if (!map.arenaCheckpointPoints.isEmpty())
            map.arenaCheckpointPoints.add(0);

        this.configuration.map().save();

        this.message(player, this.configuration.language().commandMessageCheckpointAdded
            .replace("<checkpoint>", String.valueOf(checkpointId))
            .replace("<map>", this.safe(map.id)));
        this.message(player, this.configuration.language().commandMessageCheckpointAreaInfo
            .replace("<blocks>", String.valueOf(selectedLocations.size())));

    }

    @Execute(name = "cp list")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointList(
            @Context Player player
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null)
            return;

        if (map.arenaCheckpoints.isEmpty()) {
            this.message(player, PREFIX + "<gray>No checkpoints set for map <white>" + this.safe(map.id) + "<gray>.");
            return;
        }

        String normalizedMapId = this.configuration.map().normalizedMapId(map.id);
        int token = this.nextCheckpointListToken(player);
        this.message(player, PREFIX + "<gray>Checkpoints for <white>" + this.safe(map.id) + "<gray>:");
        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            Checkpoint checkpoint = map.arenaCheckpoints.get(i);
            Location spawn = checkpoint.spawn();
            String displayName = (checkpoint.name() == null || checkpoint.name().isBlank())
                    ? "#" + checkpoint.id()
                    : checkpoint.name();

            Component line = Component.text("[", NamedTextColor.GRAY)
                .append(Component.text(i + 1, NamedTextColor.WHITE))
                .append(Component.text("] ", NamedTextColor.GRAY))
                .append(Component.text(displayName, NamedTextColor.WHITE))
                .append(Component.text(" - ", NamedTextColor.DARK_GRAY))
                .append(Component.text(spawn.getBlockX() + ", " + spawn.getBlockY() + ", " + spawn.getBlockZ(), NamedTextColor.GRAY))
                .append(Component.text(" | points ", NamedTextColor.DARK_GRAY))
                .append(Component.text(
                        i < map.arenaCheckpointPoints.size() ? map.arenaCheckpointPoints.get(i) : 0,
                        NamedTextColor.GOLD
                ))
                .append(Component.text(" | ", NamedTextColor.DARK_GRAY))
                .append(Component.text("[Teleport]", NamedTextColor.GREEN)
                    .clickEvent(ClickEvent.runCommand("/dr cp tpclick " + token + " " + checkpoint.id())))
                .append(Component.text(" | ", NamedTextColor.DARK_GRAY))
                .append(Component.text("[Delete]", NamedTextColor.RED)
                    .clickEvent(ClickEvent.runCommand("/dr cp delclick " + token + " " + checkpoint.id())));
            this.message(player, line);
        }
    }

    @Execute(name = "cp tpclick")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointTeleportClick(
            @Context Player player,
            @Arg("token") int token,
            @Arg("id") int checkpointId
    ) {
        if (!this.isCheckpointListTokenValid(player, token)) {
            this.message(player, PREFIX + "<yellow>This entry no longer exists. Please run the list command again.");
            return;
        }

        this.setupCheckpointTeleport(player, checkpointId);
    }

    @Execute(name = "cp tp")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointTeleport(
            @Context Player player,
            @Arg("id") int checkpointId
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null)
            return;

        Checkpoint checkpoint = map.arenaCheckpoints.stream()
                .filter((candidate) -> candidate.id() == checkpointId)
                .findFirst()
                .orElse(null);

        if (checkpoint == null) {
            this.message(player, PREFIX + "<red>Checkpoint <white>#" + checkpointId + "<red> was not found on map <white>" + this.safe(map.id) + "<red>.");
            return;
        }

        Location spawn = this.arenaManager.resolveMapLocation(checkpoint.spawn(), map);
        if (spawn == null || spawn.getWorld() == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapWorldUnavailable
                .replace("<map>", this.safe(map.id))
                .replace("<world>", this.safe(map.world)));
            return;
        }

        player.teleport(spawn);
        this.message(player, PREFIX + "<gray>Teleported to checkpoint <white>" + this.displayCheckpointNumber(map, checkpoint.id()) + "<gray> at <white>"
            + spawn.getBlockX() + ", " + spawn.getBlockY() + ", " + spawn.getBlockZ());
    }

    @Execute(name = "cp tp")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointTeleportMap(
            @Context Player player,
            @Arg("map") String mapId,
            @Arg("id") int checkpointId
    ) {
        this.configuration.map().ensureMapsMutable();
        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(mapId);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", mapId));
            return;
        }

        Checkpoint checkpoint = map.arenaCheckpoints.stream()
                .filter((candidate) -> candidate.id() == checkpointId)
                .findFirst()
                .orElse(null);

        if (checkpoint == null) {
            this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                    .replace("<checkpoint>", String.valueOf(checkpointId))
                    .replace("<map>", this.safe(map.id)));
            return;
        }

        this.setupMapSelection.put(player.getUniqueId(), this.configuration.map().normalizedMapId(map.id));
        Location spawn = this.arenaManager.resolveMapLocation(checkpoint.spawn(), map);
        if (spawn == null || spawn.getWorld() == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapWorldUnavailable
                .replace("<map>", this.safe(map.id))
                .replace("<world>", this.safe(map.world)));
            return;
        }

        player.teleport(spawn);
        this.message(player, PREFIX + "<gray>Teleported to checkpoint <white>" + this.displayCheckpointNumber(map, checkpoint.id()) + "<gray> at <white>"
            + spawn.getBlockX() + ", " + spawn.getBlockY() + ", " + spawn.getBlockZ());
    }

    @Execute(name = "cp delete")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointDelete(
            @Context Player player,
            @Arg("id") int checkpointId
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);

        Checkpoint removed = null;
        int removedIndex = -1;
        List<Checkpoint> checkpoints = new ArrayList<>(map.arenaCheckpoints);
        for (int i = 0; i < checkpoints.size(); i++) {
            if (checkpoints.get(i).id() != checkpointId)
                continue;

            removedIndex = i;
            removed = checkpoints.remove(i);
            break;
        }

        if (removed == null) {
            this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                    .replace("<checkpoint>", String.valueOf(checkpointId))
                    .replace("<map>", this.safe(map.id)));
            return;
        }

        map.arenaCheckpoints = checkpoints;
        if (removedIndex >= 0 && removedIndex < map.arenaCheckpointPoints.size())
            map.arenaCheckpointPoints.remove(removedIndex);
        this.normalizeCheckpointIds(map);
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageCheckpointDeleted
            .replace("<checkpoint>", String.valueOf(this.displayCheckpointNumber(map, removed.id())))
                .replace("<map>", this.safe(map.id)));

        this.setupCheckpointList(player);
    }

    @Execute(name = "cp delclick")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointDeleteClick(
            @Context Player player,
            @Arg("token") int token,
            @Arg("id") int checkpointId
    ) {
        if (!this.isCheckpointListTokenValid(player, token)) {
            this.message(player, PREFIX + "<yellow>This entry no longer exists. Please run the list command again.");
            return;
        }

        this.setupCheckpointDelete(player, checkpointId);
    }

    @Execute(name = "cp setorder")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointSetOrder(
            @Context Player player,
            @Arg("id") int checkpointId,
            @Arg("position") int position
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        if (map.arenaCheckpoints.isEmpty()) {
            this.message(player, PREFIX + "<gray>No checkpoints set for map <white>" + this.safe(map.id) + "<gray>.");
            return;
        }

        int sourceIndex = -1;
        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            if (map.arenaCheckpoints.get(i).id() == checkpointId) {
                sourceIndex = i;
                break;
            }
        }

        if (sourceIndex < 0) {
            this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                    .replace("<checkpoint>", String.valueOf(checkpointId))
                    .replace("<map>", this.safe(map.id)));
            return;
        }

        int targetIndex = Math.max(1, Math.min(position, map.arenaCheckpoints.size())) - 1;
        if (targetIndex == sourceIndex) {
            this.message(player, this.configuration.language().commandMessageCheckpointOrderUpdated
                    .replace("<checkpoint>", String.valueOf(checkpointId))
                    .replace("<position>", String.valueOf(targetIndex + 1)));
            return;
        }

        List<Checkpoint> reordered = new ArrayList<>(map.arenaCheckpoints);
        Checkpoint checkpoint = reordered.remove(sourceIndex);
        reordered.add(targetIndex, checkpoint);
        map.arenaCheckpoints = reordered;

        if (map.arenaCheckpointPoints.size() == reordered.size()) {
            List<Integer> reorderedPoints = new ArrayList<>(map.arenaCheckpointPoints);
            Integer points = reorderedPoints.remove(sourceIndex);
            reorderedPoints.add(targetIndex, points);
            map.arenaCheckpointPoints = reorderedPoints;
        }

        this.normalizeCheckpointIds(map);
        this.configuration.map().save();

        this.message(player, this.configuration.language().commandMessageCheckpointOrderUpdated
            .replace("<checkpoint>", String.valueOf(this.displayCheckpointNumber(map, checkpoint.id())))
                .replace("<position>", String.valueOf(targetIndex + 1)));
    }

    @Execute(name = "cp setfinish")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointSetFinish(
            @Context Player player,
            @Arg("id") int checkpointId
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        if (map.arenaCheckpoints.isEmpty()) {
            this.message(player, PREFIX + "<gray>No checkpoints set for map <white>" + this.safe(map.id) + "<gray>.");
            return;
        }

        int sourceIndex = -1;
        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            if (map.arenaCheckpoints.get(i).id() == checkpointId) {
                sourceIndex = i;
                break;
            }
        }

        if (sourceIndex < 0) {
            this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                    .replace("<checkpoint>", String.valueOf(checkpointId))
                    .replace("<map>", this.safe(map.id)));
            return;
        }

        List<Checkpoint> reordered = new ArrayList<>(map.arenaCheckpoints);
        Checkpoint checkpoint = reordered.remove(sourceIndex);
        reordered.add(checkpoint);
        map.arenaCheckpoints = reordered;

        if (map.arenaCheckpointPoints.size() == reordered.size()) {
            List<Integer> reorderedPoints = new ArrayList<>(map.arenaCheckpointPoints);
            Integer points = reorderedPoints.remove(sourceIndex);
            reorderedPoints.add(points);
            map.arenaCheckpointPoints = reorderedPoints;
        }

        this.normalizeCheckpointIds(map);
        map.arenaFinishCheckpointId = map.arenaCheckpoints.get(map.arenaCheckpoints.size() - 1).id();
        this.configuration.map().save();

        this.message(player, this.configuration.language().commandMessageCheckpointFinishSet
            .replace("<checkpoint>", String.valueOf(this.displayCheckpointNumber(map, map.arenaFinishCheckpointId))));
    }

    @Execute(name = "cp setnameindex")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointSetName(
            @Context Player player,
            @Arg("index") int index,
            @Arg("name") String name
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);

        if (map.arenaCheckpoints.isEmpty()) {
            this.message(player, PREFIX + "<gray>No checkpoints set for map <white>" + this.safe(map.id) + "<gray>.");
            return;
        }

        int targetIndex = index - 1;
        if (targetIndex < 0 || targetIndex >= map.arenaCheckpoints.size()) {
            this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                    .replace("<checkpoint>", String.valueOf(index))
                    .replace("<map>", this.safe(map.id)));
            return;
        }

        Checkpoint checkpoint = map.arenaCheckpoints.get(targetIndex);
        map.arenaCheckpoints.set(targetIndex, new Checkpoint(
                checkpoint.id(),
                checkpoint.spawn(),
                checkpoint.locations(),
                name
        ));
        this.configuration.map().save();

        this.message(player, this.configuration.language().commandMessageCheckpointNameSet
            .replace("<checkpoint>", String.valueOf(this.displayCheckpointNumber(map, checkpoint.id())))
                .replace("<name>", name));
    }

    @Execute(name = "cp setname")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointSetNameById(
            @Context Player player,
            @Arg("id") int checkpointId,
            @Arg("name") String name
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);

        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            Checkpoint checkpoint = map.arenaCheckpoints.get(i);
            if (checkpoint.id() != checkpointId)
                continue;

            map.arenaCheckpoints.set(i, new Checkpoint(
                    checkpoint.id(),
                    checkpoint.spawn(),
                    checkpoint.locations(),
                    name
            ));
                this.configuration.map().save();

            this.message(player, this.configuration.language().commandMessageCheckpointNameSet
                    .replace("<checkpoint>", String.valueOf(this.displayCheckpointNumber(map, checkpoint.id())))
                    .replace("<name>", name));
            return;
        }

        this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                .replace("<checkpoint>", String.valueOf(checkpointId))
                .replace("<map>", this.safe(map.id)));
    }

    @Execute(name = "cp points")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointPoints(
            @Context Player player,
            @Arg("id") int checkpointId,
            @Arg("points") int points
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);

        int index = -1;
        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            if (map.arenaCheckpoints.get(i).id() == checkpointId) {
                index = i;
                break;
            }
        }

        if (index < 0) {
            this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                    .replace("<checkpoint>", String.valueOf(checkpointId))
                    .replace("<map>", this.safe(map.id)));
            return;
        }

        while (map.arenaCheckpointPoints.size() < map.arenaCheckpoints.size())
            map.arenaCheckpointPoints.add(0);
        while (map.arenaCheckpointPoints.size() > map.arenaCheckpoints.size())
            map.arenaCheckpointPoints.remove(map.arenaCheckpointPoints.size() - 1);

        int safePoints = Math.max(0, points);
        map.arenaCheckpointPoints.set(index, safePoints);
        this.configuration.map().save();

        this.message(player, this.configuration.language().commandMessageCheckpointPointsSet
                .replace("<checkpoint>", String.valueOf(index + 1))
                .replace("<points>", String.valueOf(safePoints)));
    }

    @Execute(name = "cp move")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointMove(@Context Player player, @Arg("id") int checkpointId) {
        this.setCheckpointSpawn(player, checkpointId);
    }

    @Execute(name = "cp setregion")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCheckpointSetRegion(
            @Context Player player,
            @Arg("id") int checkpointId
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        List<Location> selected = this.locations(player);
        if (selected.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageCheckpointAreaEmpty);
            return;
        }

        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            Checkpoint checkpoint = map.arenaCheckpoints.get(i);
            if (checkpoint.id() != checkpointId)
                continue;

            map.arenaCheckpoints.set(i, new Checkpoint(
                    checkpoint.id(),
                    checkpoint.spawn(),
                    selected,
                    checkpoint.name()
            ));
            this.configuration.map().save();

            this.message(player, PREFIX + "<green>Updated checkpoint <white>#"
                    + this.displayCheckpointNumber(map, checkpoint.id())
                    + "<green> trigger region to <white>" + selected.size() + "<green> block(s).");
            return;
        }

        this.message(player, this.configuration.language().commandMessageCheckpointNotFound
                .replace("<checkpoint>", String.valueOf(checkpointId))
                .replace("<map>", this.safe(map.id)));
    }

    @Execute(name = "addspawn")
    @Permission("mrstudios.command.deathrun.setup")
    public void addSpawn(
            @Context Player player,
            @Arg("role") Role role
    ) {
        this.addRoleSpawn(player, role);
    }

    @Execute(name = "spawn add")
    @Permission("mrstudios.command.deathrun.setup")
    public void addSpawnAlias(
            @Context Player player,
            @Arg("role") Role role
    ) {
        this.addRoleSpawn(player, role);
    }

    @Execute(name = "spawn list")
    @Permission("mrstudios.command.deathrun.setup")
    public void listSpawns(
            @Context Player player,
            @Arg("role") Role role
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null || !this.validSpawnRole(player, role))
            return;

        List<Location> spawns = this.spawnLocations(map, role);
        this.message(player, this.configuration.language().commandMessageRoleSpawnListHeader
                .replace("<role>", role.name())
                .replace("<map>", this.safe(map.id))
                .replace("<count>", String.valueOf(spawns.size())));

        if (spawns.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageRoleSpawnListEmpty
                    .replace("<role>", role.name()));
            return;
        }

        for (int i = 0; i < spawns.size(); i++) {
            Location location = spawns.get(i);
            String world = location == null || location.getWorld() == null ? "unresolved" : location.getWorld().getName();
            int x = location == null ? 0 : location.getBlockX();
            int y = location == null ? 0 : location.getBlockY();
            int z = location == null ? 0 : location.getBlockZ();
            this.message(player, this.configuration.language().commandMessageRoleSpawnListLine
                    .replace("<index>", String.valueOf(i + 1))
                    .replace("<world>", world)
                    .replace("<x>", String.valueOf(x))
                    .replace("<y>", String.valueOf(y))
                    .replace("<z>", String.valueOf(z)));
        }
    }

    @Execute(name = "spawn tp")
    @Permission("mrstudios.command.deathrun.setup")
    public void teleportToSpawn(
            @Context Player player,
            @Arg("role") Role role,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null || !this.validSpawnRole(player, role))
            return;

        List<Location> spawns = this.spawnLocations(map, role);
        Location location = this.spawnAt(player, role, spawns, index);
        if (location == null)
            return;

        Location resolved = this.arenaManager.resolveMapLocation(location, map);
        if (resolved == null || resolved.getWorld() == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapWorldUnavailable
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", this.safe(map.world)));
            return;
        }

        player.teleport(resolved);
        this.message(player, this.configuration.language().commandMessageRoleSpawnTeleported
                .replace("<role>", role.name())
                .replace("<index>", String.valueOf(index)));
    }

    @Execute(name = "spawn move")
    @Permission("mrstudios.command.deathrun.setup")
    public void moveSpawn(
            @Context Player player,
            @Arg("role") Role role,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.validSpawnRole(player, role))
            return;
        if (!this.playerInConfiguredMapWorld(player, map))
            return;

        List<Location> spawns = this.spawnLocations(map, role);
        if (this.spawnAt(player, role, spawns, index) == null)
            return;

        Location target = this.safeSetupSpawn(player);
        if (target == null) return;
        spawns.set(index - 1, target);
        this.markCustomRoleSpawns(map, role);
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageRoleSpawnMoved
                .replace("<role>", role.name())
                .replace("<index>", String.valueOf(index)));
    }

    @Execute(name = "spawn delete")
    @Permission("mrstudios.command.deathrun.setup")
    public void deleteSpawn(
            @Context Player player,
            @Arg("role") Role role,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.validSpawnRole(player, role))
            return;

        List<Location> spawns = this.spawnLocations(map, role);
        if (this.spawnAt(player, role, spawns, index) == null)
            return;

        spawns.remove(index - 1);
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageRoleSpawnDeleted
                .replace("<role>", role.name())
                .replace("<index>", String.valueOf(index)));
    }

    @Execute(name = "spawn clear")
    @Permission("mrstudios.command.deathrun.setup")
    public void clearSpawns(
            @Context Player player,
            @Arg("role") Role role
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.validSpawnRole(player, role))
            return;

        List<Location> spawns = this.spawnLocations(map, role);
        int removed = spawns.size();
        spawns.clear();
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageRoleSpawnCleared
                .replace("<role>", role.name())
                .replace("<count>", String.valueOf(removed)));
    }

    private void addRoleSpawn(
            @NotNull Player player,
            @NotNull Role role
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.validSpawnRole(player, role))
            return;
        if (!this.playerInConfiguredMapWorld(player, map))
            return;

        Location target = this.safeSetupSpawn(player);
        if (target == null) return;
        this.spawnLocations(map, role).add(target);
        this.markCustomRoleSpawns(map, role);
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageRoleSpawnAdded.replace("<role>", role.name()));
    }

    private void markCustomRoleSpawns(MapConfiguration.MapDefinition map, Role role) {
        if (role == RUNNER) map.arenaCustomRunnerSpawns = true;
        else if (role == DEATH) map.arenaCustomDeathSpawns = true;
    }

    @Execute(name = "runnerstart")
    @Permission("mrstudios.command.deathrun.setup")
    public void setRunnerMainStart(@Context Player player,@Arg("map") String mapId) {
        var map=this.configuration.map().getMapById(mapId);
        if (map == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapMissing.replace("<map>", this.safe(mapId)));
            return;
        }
        if (!this.playerInConfiguredMapWorld(player,map)) return;
        var runtime=this.arenaManager.runtimeByMapId(map.id);
        if(runtime!=null && runtime.arena().getGameState()!=pl.mrstudios.deathrun.api.arena.enums.GameState.WAITING) {
            this.message(player,PREFIX+"<red>请先停止比赛，再设置赛道起点。"); return;
        }
        Location target = this.safeSetupSpawn(player);
        if (target == null) return;
        Location previous=map.arenaRunnerStartLocation;
        map.arenaRunnerStartLocation=target;
        try {
            pl.mrstudios.deathrun.config.AtomicConfigurationSave.save(this.configuration.map());
            this.message(player,PREFIX+"<green>已保存 Runner 赛道起点和朝向；下一局从这里开始。");
        } catch(Exception failure) {
            map.arenaRunnerStartLocation=previous;
            this.message(player,PREFIX+"<red>起点保存失败："+this.safe(String.valueOf(failure.getMessage())));
        }
    }

    @Execute(name = "cp setspawn")
    @Permission("mrstudios.command.deathrun.setup")
    public void setCheckpointSpawn(@Context Player player, @Arg("id") int checkpointId) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map)) return;
        this.ensureMutableSetupCollections(map);
        Location target = this.safeSetupSpawn(player);
        if (target == null) return;
        for (int i=0; i<map.arenaCheckpoints.size(); i++) {
            Checkpoint cp=map.arenaCheckpoints.get(i);
            if (cp.id() != checkpointId) continue;
            var previousCheckpoints = new ArrayList<>(map.arenaCheckpoints);
            var previousCustom = new ArrayList<>(map.arenaCustomCheckpointSpawns);
            map.arenaCheckpoints.set(i,new Checkpoint(cp.id(),target,cp.locations(),cp.name()));
            if (!map.arenaCustomCheckpointSpawns.contains(checkpointId)) map.arenaCustomCheckpointSpawns.add(checkpointId);
            try {
                pl.mrstudios.deathrun.config.AtomicConfigurationSave.save(this.configuration.map());
            } catch (Exception failure) {
                map.arenaCheckpoints = previousCheckpoints;
                map.arenaCustomCheckpointSpawns = previousCustom;
                this.plugin.getLogger().warning("[DeathRun] Checkpoint spawn save failed: " + failure);
                this.message(player, this.configuration.language().commandMessageSpawnSaveFailed);
                return;
            }
            this.message(player, PREFIX + "<green>已保存检查点 #" + checkpointId + " 的复活位置和朝向。");
            return;
        }
        this.message(player, PREFIX + "<red>找不到检查点 #" + checkpointId);
    }

    private @Nullable Location safeSetupSpawn(@NotNull Player player) {
        Location target = player.getLocation().clone();
        if (pl.mrstudios.deathrun.classic.runner.SpawnSafety.isSafe(target)) return target;
        this.message(player, this.configuration.language().commandMessageSpawnUnsafe);
        return null;
    }

    private boolean validSpawnRole(
            @NotNull Player player,
            @NotNull Role role
    ) {
        if (role == RUNNER || role == DEATH)
            return true;

        this.message(player, this.configuration.language().commandMessageRoleInvalid);
        return false;
    }

    private @NotNull List<Location> spawnLocations(
            @NotNull MapConfiguration.MapDefinition map,
            @NotNull Role role
    ) {
        this.ensureMutableSetupCollections(map);
        return role == DEATH ? map.arenaDeathSpawnLocations : map.arenaRunnerSpawnLocations;
    }

    private @Nullable Location spawnAt(
            @NotNull Player player,
            @NotNull Role role,
            @NotNull List<Location> spawns,
            int index
    ) {
        if (index < 1 || index > spawns.size()) {
            this.message(player, this.configuration.language().commandMessageRoleSpawnNotFound
                    .replace("<role>", role.name())
                    .replace("<index>", String.valueOf(index)));
            return null;
        }

        return spawns.get(index - 1);
    }

    private boolean playerInConfiguredMapWorld(
            @NotNull Player player,
            @NotNull MapConfiguration.MapDefinition map
    ) {
        World mapWorld = map.world == null || map.world.isBlank()
                ? null
                : this.plugin.getServer().getWorld(map.world);

        if (mapWorld == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapWorldUnavailable
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", this.safe(map.world)));
            return false;
        }

        if (!player.getWorld().getUID().equals(mapWorld.getUID())) {
            this.message(player, this.configuration.language().commandMessageRoleSpawnWrongWorld
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", mapWorld.getName()));
            return false;
        }

        return true;
    }

    @Execute(name = "trap add")
    @Permission("mrstudios.command.deathrun.setup")
    public void addTrap(
            @Context Player player,
            @Arg("type") String type
    ) throws Exception {
        this.trap(player, type, (Object) null);
    }

    @Execute(name = "trap add")
    @Permission("mrstudios.command.deathrun.setup")
    public void addTrap(
            @Context Player player,
            @Arg("type") String type,
            @Arg("material") Material material
    ) throws Exception {
        this.trap(player, type, material);
    }

    @Execute(name = "trap add")
    @Permission("mrstudios.command.deathrun.setup")
    public void addTrap(
            @Context Player player,
            @Arg("type") String type,
            @Arg("particle") Particle particle
    ) throws Exception {
        this.trap(player, type, particle, 5, 0.25);
    }

    @Execute(name = "trap add")
    @Permission("mrstudios.command.deathrun.setup")
    public void addTrap(
            @Context Player player,
            @Arg("type") String type,
            @Arg("particle") Particle particle,
            @Arg("count") int count,
            @Arg("offset") double offset
    ) throws Exception {
        this.trap(player, type, particle, count, offset);
    }

    @Execute(name = "trap list")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapList(
            @Context Player player
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null)
            return;

        if (map.arenaTraps.isEmpty()) {
            this.message(player, PREFIX + "<gray>No traps set for map <white>" + this.safe(map.id) + "<gray>.");
            return;
        }

        this.message(player, PREFIX + "<gray>Traps for <white>" + this.safe(map.id) + "<gray>:");
        int token = this.nextTrapListToken(player);
        for (int i = 0; i < map.arenaTraps.size(); i++) {
            ITrap trap = map.arenaTraps.get(i);
            Location button = this.arenaManager.resolveMapLocation(trap.getButton(), map);
            String trapName = trap.getClass().getSimpleName().replace("Trap", "");
            long durationSeconds = trap.getDuration().toSeconds();

            String coordinates = (button != null && button.getWorld() != null)
                    ? button.getBlockX() + ", " + button.getBlockY() + ", " + button.getBlockZ()
                    : "unknown";

                Component line = Component.text("[", NamedTextColor.GRAY)
                    .append(Component.text(i + 1, NamedTextColor.WHITE))
                    .append(Component.text("] ", NamedTextColor.GRAY))
                    .append(Component.text(trapName, NamedTextColor.WHITE))
                    .append(Component.text(" - button ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(coordinates, NamedTextColor.GRAY))
                    .append(Component.text(" | targets ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(trap.getLocations().size(), NamedTextColor.WHITE))
                    .append(Component.text(" | duration ", NamedTextColor.DARK_GRAY))
                    .append(Component.text(durationSeconds + "s", NamedTextColor.WHITE))
                    .append(Component.text(" | ", NamedTextColor.DARK_GRAY))
                    .append(Component.text("[Teleport]", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/dr trap tpclick " + token + " " + (i + 1))))
                    .append(Component.text(" | ", NamedTextColor.DARK_GRAY))
                    .append(Component.text("[Delete]", NamedTextColor.RED)
                        .clickEvent(ClickEvent.runCommand("/dr trap delclick " + token + " " + (i + 1))));
                this.message(player, line);
        }
    }

    @Execute(name = "trap tpclick")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapTeleportClick(
            @Context Player player,
            @Arg("token") int token,
            @Arg("index") int index
    ) {
        if (!this.isTrapListTokenValid(player, token)) {
            this.message(player, PREFIX + "<yellow>This entry no longer exists. Please run the list command again.");
            return;
        }

        this.setupTrapTeleport(player, index);
    }

    @Execute(name = "trap tp")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapTeleport(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null)
            return;

        if (index <= 0 || index > map.arenaTraps.size()) {
            this.message(player, PREFIX + "<red>Trap <white>#" + index + "<red> was not found on map <white>" + this.safe(map.id) + "<red>.");
            return;
        }

        ITrap trap = map.arenaTraps.get(index - 1);
        Location button = this.arenaManager.resolveMapLocation(trap.getButton(), map);
        if (button == null || button.getWorld() == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapWorldUnavailable
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", this.safe(map.world)));
            return;
        }

        player.teleport(button.toCenterLocation());
        this.message(player, PREFIX + "<gray>Teleported to trap <white>#" + index + "<gray> at <white>"
                + button.getBlockX() + ", " + button.getBlockY() + ", " + button.getBlockZ());
    }

    @Execute(name = "trap delete")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapDelete(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);

        if (index <= 0 || index > map.arenaTraps.size()) {
            this.message(player, PREFIX + "<red>Trap <white>#" + index + "<red> was not found on map <white>" + this.safe(map.id) + "<red>.");
            return;
        }

        ITrap removed = map.arenaTraps.remove(index - 1);
        this.configuration.map().save();

        String trapName = removed.getClass().getSimpleName().replace("Trap", "");
        this.message(player, PREFIX + "<green>Deleted trap <white>#" + index + " <green>(" + trapName + ") from map <white>" + this.safe(map.id) + "<green>.");

        this.setupTrapList(player);
    }

    @Execute(name = "trap delclick")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapDeleteClick(
            @Context Player player,
            @Arg("token") int token,
            @Arg("index") int index
    ) {
        if (!this.isTrapListTokenValid(player, token)) {
            this.message(player, PREFIX + "<yellow>This entry no longer exists. Please run the list command again.");
            return;
        }

        this.setupTrapDelete(player, index);
    }

    @Execute(name = "trap setorder")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapSetOrder(
            @Context Player player,
            @Arg("index") int index,
            @Arg("position") int position
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);
        if (index < 1 || index > map.arenaTraps.size()) {
            this.message(player, PREFIX + "<red>Trap <white>#" + index + "<red> was not found on map <white>" + this.safe(map.id) + "<red>.");
            return;
        }
        if (position < 1 || position > map.arenaTraps.size()) {
            this.message(player, PREFIX + "<red>Trap position <white>" + position + "<red> is invalid; choose 1.." + map.arenaTraps.size() + ".");
            return;
        }

        ITrap selected = map.arenaTraps.remove(index - 1);
        map.arenaTraps.add(position - 1, selected);
        this.configuration.map().save();
        this.message(player, PREFIX + "<green>Moved trap <white>#" + index + "<green> to position <white>#" + position + "<green>.");
        this.setupTrapList(player);
    }

    @Execute(name = "trap setbutton")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapSetButton(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        this.ensureMutableSetupCollections(map);
        if (index < 1 || index > map.arenaTraps.size()) {
            this.message(player, PREFIX + "<red>Trap <white>#" + index + "<red> was not found on map <white>" + this.safe(map.id) + "<red>.");
            return;
        }

        Block target = player.getTargetBlock(null, 250);
        if (!this.isSupportedTrapButton(target)) {
            this.message(player, this.configuration.language().commandMessageTrapLookAtButton);
            return;
        }

        map.arenaTraps.get(index - 1).setButton(target.getLocation());
        this.configuration.map().save();
        this.message(player, PREFIX + "<green>Updated activation button for trap <white>#" + index + "<green>.");
    }

    @Execute(name = "trap setregion")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupTrapSetRegion(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        this.ensureMutableSetupCollections(map);
        if (index < 1 || index > map.arenaTraps.size()) {
            this.message(player, PREFIX + "<red>Trap <white>#" + index + "<red> was not found on map <white>" + this.safe(map.id) + "<red>.");
            return;
        }

        List<Location> selected = this.locations(player);
        if (selected.isEmpty()) {
            this.message(player, PREFIX + "<red>Select a non-empty WorldEdit region in the current map world first.");
            return;
        }

        ITrap trap = map.arenaTraps.get(index - 1);
        List<Location> filtered;
        if (trap instanceof pl.mrstudios.deathrun.arena.trap.impl.TrapDisappearingBlocks disappearingBlocks)
            filtered = trap.filter(selected, disappearingBlocks.getMaterial());
        else
            filtered = trap.filter(selected);

        if (filtered.isEmpty()) {
            this.message(player, PREFIX + "<red>The selected region contains no valid target blocks for trap <white>#" + index + "<red>.");
            return;
        }

        trap.setLocations(filtered);
        this.configuration.map().save();
        this.message(player, PREFIX + "<green>Updated trap <white>#" + index + "<green> target region to <white>" + filtered.size() + "<green> block(s).");
    }

    private boolean isSupportedTrapButton(
            @NotNull Block target
    ) {
        return target.getType().name().endsWith("_BUTTON");
    }

    @Execute(name = "edit create")
    @Permission("mrstudios.command.deathrun.setup")
    public void setupCreate(
            @Context Player player,
            @Arg("name") String name
    ) {

        this.configuration.map().ensureMapsMutable();
        String normalized = this.configuration.map().normalizedMapId(name);
        if (this.configuration.map().getMapById(normalized) != null) {
            this.message(player, this.configuration.language().commandMessageSetupMapAlreadyExists.replace("<map>", normalized));
            return;
        }

        MapConfiguration.MapDefinition map = new MapConfiguration.MapDefinition();
        map.id = normalized;
        map.name = name;
        if (!this.arenaManager.legacyArenaWorld(player.getWorld())
                || this.arenaManager.runtimeByMapId(normalized) != null) {
            this.message(player,PREFIX + "<red>请使用独立且未占用的跑酷世界和地图编号。");
            return;
        }
        map.world = player.getWorld().getName();
        map.arenaSetupEnabled = true;

        this.configuration.map().maps.add(map);
        this.setupMapSelection.put(player.getUniqueId(), normalized);
        this.setupEditModePlayers.add(player.getUniqueId());

        this.configuration.map().save();
        this.arenaManager.reloadRuntime(normalized);

        this.message(player, this.configuration.language().commandMessageSetupMapCreated
                .replace("<map>", map.id)
                .replace("<world>", map.world));
        this.message(player, this.configuration.language().commandMessageSetupMapSelected.replace("<map>", map.id));
        this.message(player, this.configuration.language().commandMessageSetupEditModeEntered.replace("<map>", this.safe(map.id)));
    }

    @Execute(name = "setbarrier")
    @Permission("mrstudios.command.deathrun.setup")
    public void setStartBarrier(
            @Context Player player
    ) {
        this.setStartBarrier(player, null);
    }

    @Execute(name = "setbarrier")
    @Permission("mrstudios.command.deathrun.setup")
    public void setStartBarrier(
            @Context Player player,
            @Arg("material") Material material
    ) {

        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        List<Location> locations = this.locations(player);

        if (material != null)
            locations.removeIf((location) -> !location.getBlock().getType().equals(material));

        if (locations.isEmpty()) {
            this.message(player, PREFIX + "<red>Select a non-empty WorldEdit barrier region in the current map world first.");
            return;
        }

        map.arenaStartBarrierBlocks = locations;
        map.arenaStartBarrierRestoreMaterials = locations.stream()
            .map((location) -> location.getBlock().getType())
            .toList();
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageStartBarrierSet);

    }

    @Execute(name = "setlobby")
    @Permission("mrstudios.command.deathrun.setup")
    public void setWaitingLobby(
            @Context Player player
    ) {

        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        map.arenaWaitingLobbyLocation = player.getLocation().clone();
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageWaitingLobbySet);

    }

    @Execute(name = "sethub")
    @Permission("mrstudios.command.deathrun.setup")
    public void setMainHub(
            @Context Player player
    ) {
        this.configuration.plugin().mainHubLocation = player.getLocation().toCenterLocation();
        this.configuration.plugin().save();
        this.message(player, "<gold>[DR]</gold> <gray>Main hub location set to your current position.");
    }

    @Execute(name = "addteleport")
    @Permission("mrstudios.command.deathrun.setup")
    public void addTeleportPad(
            @Context Player player
    ) {
        this.addTeleportPadInternal(player);
    }

    @Execute(name = "teleport add")
    @Permission("mrstudios.command.deathrun.setup")
    public void addTeleportPadAlias(
            @Context Player player
    ) {
        this.addTeleportPadInternal(player);
    }

    @Execute(name = "teleport list")
    @Permission("mrstudios.command.deathrun.setup")
    public void listTeleportPads(
            @Context Player player
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);
        if (map.teleportPads.isEmpty()) {
            this.message(player, PREFIX + "<gray>No teleport pads set for map <white>" + this.safe(map.id) + "<gray>.");
            return;
        }

        this.message(player, PREFIX + "<gray>Teleport pads for <white>" + this.safe(map.id) + "<gray>:");
        for (int i = 0; i < map.teleportPads.size(); i++) {
            TeleportPad pad = map.teleportPads.get(i);
            Location source = this.arenaManager.resolveMapLocation(pad.padLocation(), map);
            Location destination = this.arenaManager.resolveMapLocation(pad.teleportLocation(), map);
            this.message(player, PREFIX + "<gray>#<white>" + (i + 1)
                    + " <dark_gray>| <gray>source <white>" + this.locationSummary(source)
                    + " <dark_gray>-> <gray>destination <white>" + this.locationSummary(destination));
        }
    }

    @Execute(name = "teleport tp")
    @Permission("mrstudios.command.deathrun.setup")
    public void teleportToTeleportPad(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null)
            return;

        TeleportPad pad = this.teleportPadAt(player, map, index);
        if (pad == null)
            return;

        Location source = this.arenaManager.resolveMapLocation(pad.padLocation(), map);
        if (source == null || source.getWorld() == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapWorldUnavailable
                    .replace("<map>", this.safe(map.id))
                    .replace("<world>", this.safe(map.world)));
            return;
        }

        player.teleport(source.toCenterLocation().add(0, 1, 0));
        this.message(player, PREFIX + "<green>Teleported to teleport pad <white>#" + index + "<green>.");
    }

    @Execute(name = "teleport setsource")
    @Permission("mrstudios.command.deathrun.setup")
    public void setTeleportPadSource(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        TeleportPad pad = this.teleportPadAt(player, map, index);
        if (pad == null)
            return;

        Location source = this.selectedTeleportPressurePlate(player);
        if (source == null)
            return;

        map.teleportPads.set(index - 1, new TeleportPad(source, pad.teleportLocation()));
        this.configuration.map().save();
        this.message(player, PREFIX + "<green>Updated teleport pad <white>#" + index + "<green> source pressure plate.");
    }

    @Execute(name = "teleport setdestination")
    @Permission("mrstudios.command.deathrun.setup")
    public void setTeleportPadDestination(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        TeleportPad pad = this.teleportPadAt(player, map, index);
        if (pad == null)
            return;

        Location destination = player.getLocation().toCenterLocation().add(0, -0.5, 0);
        map.teleportPads.set(index - 1, new TeleportPad(pad.padLocation(), destination));
        this.configuration.map().save();
        this.message(player, PREFIX + "<green>Updated teleport pad <white>#" + index + "<green> destination.");
    }

    @Execute(name = "teleport delete")
    @Permission("mrstudios.command.deathrun.setup")
    public void deleteTeleportPad(
            @Context Player player,
            @Arg("index") int index
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        if (this.teleportPadAt(player, map, index) == null)
            return;

        map.teleportPads.remove(index - 1);
        this.configuration.map().save();
        this.message(player, PREFIX + "<green>Deleted teleport pad <white>#" + index + "<green>.");
    }

    @Execute(name = "teleport clear")
    @Permission("mrstudios.command.deathrun.setup")
    public void clearTeleportPads(
            @Context Player player
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.ensureMutableSetupCollections(map);
        int removed = map.teleportPads.size();
        map.teleportPads.clear();
        this.configuration.map().save();
        this.message(player, PREFIX + "<green>Cleared <white>" + removed + "<green> teleport pad(s).");
    }

    private void addTeleportPadInternal(
            @NotNull Player player
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        Location source = this.selectedTeleportPressurePlate(player);
        if (source == null)
            return;

        Location destination = player.getLocation().toCenterLocation().add(0, -0.5, 0);
        map.teleportPads.add(new TeleportPad(source, destination));
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageTeleportPadAdded);
    }

    private @Nullable TeleportPad teleportPadAt(
            @NotNull Player player,
            @NotNull MapConfiguration.MapDefinition map,
            int index
    ) {
        this.ensureMutableSetupCollections(map);
        if (index < 1 || index > map.teleportPads.size()) {
            this.message(player, PREFIX + "<red>Teleport pad <white>#" + index + "<red> was not found on map <white>" + this.safe(map.id) + "<red>.");
            return null;
        }

        return map.teleportPads.get(index - 1);
    }

    private @Nullable Location selectedTeleportPressurePlate(
            @NotNull Player player
    ) {
        List<Location> pressurePlates = this.locations(player).stream()
                .filter(Objects::nonNull)
                .filter(location -> location.getWorld() != null)
                .filter(location -> location.getBlock().getType().name().endsWith("_PRESSURE_PLATE"))
                .toList();

        if (pressurePlates.size() != 1) {
            this.message(player, PREFIX + "<red>Select exactly one pressure plate in the current map world with WorldEdit.");
            return null;
        }

        return pressurePlates.get(0);
    }

    private @NotNull List<Path> legacyDatapackRoots(
            @NotNull World world
    ) {
        Set<Path> roots = new java.util.LinkedHashSet<>();
        Path current = world.getWorldFolder().toPath().toAbsolutePath().normalize();

        for (int depth = 0; current != null && depth < 6; depth++) {
            Path datapacks = current.resolve("datapacks");
            if (java.nio.file.Files.isDirectory(datapacks))
                roots.add(datapacks.toAbsolutePath().normalize());

            current = current.getParent();
        }

        return new ArrayList<>(roots);
    }

    private int appendLegacyFunctionCommands(
            @NotNull List<String> reportLines,
            @NotNull String source,
            @NotNull String content
    ) {
        int matches = 0;
        String[] lines = content.split("\\R", -1);

        for (int index = 0; index < lines.length; index++) {
            String trimmed = lines[index].trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#"))
                continue;

            if (!this.isLegacyRelevantCommand(trimmed))
                continue;

            matches++;
            reportLines.add(source
                    + ":" + (index + 1)
                    + " | " + this.legacyReportText(trimmed));
        }

        return matches;
    }

    private boolean isLegacyRelevantCommand(
            @NotNull String command
    ) {
        String normalized = command.toLowerCase(java.util.Locale.ROOT);
        if (normalized.startsWith("/"))
            normalized = normalized.substring(1).trim();

        return normalized.startsWith("fill ")
                || normalized.startsWith("clone ")
                || normalized.startsWith("setblock ")
                || normalized.startsWith("tp ")
                || normalized.startsWith("teleport ")
                || normalized.startsWith("execute ")
                || normalized.startsWith("summon ")
                || normalized.startsWith("effect ")
                || normalized.startsWith("particle ")
                || normalized.startsWith("playsound ")
                || normalized.startsWith("kill ")
                || normalized.startsWith("function ")
                || normalized.startsWith("schedule ")
                || normalized.startsWith("scoreboard ")
                || normalized.startsWith("data ")
                || normalized.startsWith("tag ");
    }

    private @NotNull String blockSummary(
            @NotNull Block block
    ) {
        return block.getWorld().getName()
                + " " + block.getX()
                + "," + block.getY()
                + "," + block.getZ()
                + " type=" + block.getType().name();
    }

    private @NotNull String legacyReportText(
            @Nullable String value
    ) {
        if (value == null || value.isBlank())
            return "-";

        return value
                .replace("\r", " ")
                .replace("\n", " ")
                .trim();
    }

    private @NotNull String legacyScanText(
            @Nullable String value
    ) {
        if (value == null || value.isBlank())
            return "-";

        String cleaned = value
                .replace("\r", " ")
                .replace("\n", " ")
                .replace("<", "(")
                .replace(">", ")")
                .trim();

        int maxLength = 180;
        return cleaned.length() <= maxLength
                ? cleaned
                : cleaned.substring(0, maxLength) + "...";
    }

    private @NotNull String regionSummary(
            @Nullable List<Location> locations
    ) {
        if (locations == null || locations.isEmpty())
            return "0 blocks";

        List<Location> valid = locations.stream()
                .filter(Objects::nonNull)
                .filter(location -> location.getWorld() != null)
                .toList();
        if (valid.isEmpty())
            return locations.size() + " blocks (unresolved)";

        int minX = valid.stream().mapToInt(Location::getBlockX).min().orElse(0);
        int minY = valid.stream().mapToInt(Location::getBlockY).min().orElse(0);
        int minZ = valid.stream().mapToInt(Location::getBlockZ).min().orElse(0);
        int maxX = valid.stream().mapToInt(Location::getBlockX).max().orElse(0);
        int maxY = valid.stream().mapToInt(Location::getBlockY).max().orElse(0);
        int maxZ = valid.stream().mapToInt(Location::getBlockZ).max().orElse(0);
        String world = valid.get(0).getWorld().getName();

        return locations.size() + " blocks "
                + world + " ["
                + minX + "," + minY + "," + minZ
                + " -> "
                + maxX + "," + maxY + "," + maxZ
                + "]";
    }

    private @NotNull String locationSummary(
            @Nullable Location location
    ) {
        if (location == null || location.getWorld() == null)
            return "unresolved";

        return location.getWorld().getName()
                + " " + location.getBlockX()
                + ", " + location.getBlockY()
                + ", " + location.getBlockZ();
    }

    @Execute(name = "save")
    @Permission("mrstudios.command.deathrun.setup")
    public void save(
            @Context Player player
    ) {

        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null)
            return;

        this.rebuildBarrierSnapshot(map);

        List<String> issues = this.mapPromotionIssues(map, false);
        if (!issues.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageSetupMapPreflightFailed
                    .replace("<map>", this.safe(map.id))
                    .replace("<issues>", String.join(", ", issues)));
            return;
        }

        String worldName = map.world;
        World world = this.plugin.getServer().getWorld(worldName);
        if (world == null) {
            this.message(player, this.configuration.language().commandMessageSetupMapBackupWorldMissing.replace("<world>", worldName));
            return;
        }

        try {
            this.refreshWorldBackup(map, world);
        } catch (Exception exception) {
            throw new RuntimeException("Unable to save world backup due to an exception.", exception);
        }

        map.arenaSetupEnabled = false;
        this.configuration.map().save();
        this.saveMapWorldNow(map.world);
        this.setupEditModePlayers.remove(player.getUniqueId());
        this.arenaManager.setMapEditLocked(this.configuration.map().normalizedMapId(map.id), false);
        this.arenaManager.returnPlayerToHub(player);

        this.message(player, this.configuration.language().commandMessageSetupMapPreflightPassed.replace("<map>", this.safe(map.id)));
        this.message(player, this.configuration.language().commandMessageSaveSuccess);
        this.message(player, this.configuration.language().commandMessageSetupEditModeSaved);

    }

    @Execute(name = "cancel")
    @Permission("mrstudios.command.deathrun.setup")
    public void cancelSetup(
            @Context Player player
    ) {
        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, false);
        if (map == null)
            return;

        this.setupEditModePlayers.remove(player.getUniqueId());
        this.saveMapWorldNow(map.world);
        this.arenaManager.setMapEditLocked(this.configuration.map().normalizedMapId(map.id), false);
        this.setupMapSelection.remove(player.getUniqueId());
        this.arenaManager.returnPlayerToHub(player);

        this.message(player, this.configuration.language().commandMessageSetupEditModeCancelled
                .replace("<map>", this.safe(map.id)));
    }

    protected void message(
            @NotNull Player player, String message,
            @Nullable Object... args
    ) {
        String content = (args != null && args.length > 0)
            ? java.lang.String.format(message, args)
            : message;
        content = this.parsePlaceholders(player, content);
        player.sendMessage(miniMessage().deserialize(content));
    }

    protected void message(
            @NotNull Player player,
            @NotNull Component component
    ) {
        player.sendMessage(component);
    }

    private void message(
            @NotNull CommandSender sender,
            @NotNull String message
    ) {
        if (sender instanceof Player player) {
            player.sendMessage(miniMessage().deserialize(this.parsePlaceholders(player, message)));
            return;
        }

        sender.sendMessage(miniMessage().deserialize(message));
    }

    private @NotNull String parsePlaceholders(
            @NotNull Player player,
            @NotNull String content
    ) {
        if (this.plugin.getServer().getPluginManager().getPlugin("PlaceholderAPI") == null)
            return content;

        return PlaceholderAPI.setPlaceholders(player, content);
    }

    protected List<Location> locations(@NotNull Player player) {

        try {

            List<Location> locations = new ArrayList<>();
            LocalSession session = this.worldEdit.getSessionManager().findByName(player.getName());

            assert session != null;
            com.sk89q.worldedit.world.World selectionWorld = session.getSelectionWorld();
            if (selectionWorld == null || !selectionWorld.getName().equals(player.getWorld().getName()))
                return emptyList();

            Region region = session.getSelection(selectionWorld);
            region.forEach((vector) -> locations.add(adapt(player.getWorld(), vector)));

            return locations;

        } catch (@NotNull Exception ignored) {}

        return emptyList();

    }

    protected void trap(
            @NotNull Player player,
            @NotNull String type,
            @Nullable Object... objects
    ) throws Exception {

        MapConfiguration.MapDefinition map = this.selectedMapForSetup(player, true);
        if (map == null || !this.playerInConfiguredMapWorld(player, map))
            return;

        Block target = player.getTargetBlock(null, 250);
        List<Location> locations = this.locations(player);
        Class<? extends ITrap> trapClass = this.trapRegistry.get(type.toUpperCase());

        if (!this.isSupportedTrapButton(target)) {
            this.message(player, this.configuration.language().commandMessageTrapLookAtButton);
            return;
        }

        if (locations.isEmpty()) {
            this.message(player, PREFIX + "<red>Select a non-empty WorldEdit region in the current map world first.");
            return;
        }

        if (trapClass == null) {
            this.message(player, this.configuration.language().commandMessageTrapNotExists.replace("<type>", type.toUpperCase()));
            return;
        }

        ITrap trap = trapClass.getDeclaredConstructor().newInstance();

        trap.setButton(target.getLocation());
        List<Location> filteredLocations = trap.filter(locations, objects);
        if (filteredLocations.isEmpty()) {
            this.message(player, PREFIX + "<red>The selected region contains no valid target blocks for this trap type.");
            return;
        }

        trap.setLocations(filteredLocations);
        ofNullable(objects).ifPresent(trap::setExtra);

        map.arenaTraps.add(trap);
        this.configuration.map().save();
        this.message(player, this.configuration.language().commandMessageTrapAdded.replace("<type>", type.toUpperCase()));

    }

    private @Nullable MapConfiguration.MapDefinition selectedMapForSetup(
            @NotNull Player player,
            boolean requireSetupEnabled
    ) {
        if (!this.setupEditModePlayers.contains(player.getUniqueId())) {
            this.message(player, this.configuration.language().commandMessageSetupEditModeRequired);
            return null;
        }

        this.configuration.map().ensureMapsMutable();
        List<MapConfiguration.MapDefinition> maps = this.configuration.map().resolvedMaps();
        if (maps.isEmpty()) {
            this.message(player, this.configuration.language().commandMessageSetupMapListEmpty);
            return null;
        }

        String selected = this.setupMapSelection.get(player.getUniqueId());
        if (selected == null || selected.isBlank()) {
            if (maps.size() == 1) {
                selected = this.configuration.map().normalizedMapId(maps.get(0).id);
                this.setupMapSelection.put(player.getUniqueId(), selected);
            } else {
                this.message(player, this.configuration.language().commandMessageSetupMapNoSelection);
                return null;
            }
        }

        MapConfiguration.MapDefinition map = this.configuration.map().getMapById(selected);
        if (map == null) {
            if (maps.size() == 1) {
                this.setupMapSelection.put(player.getUniqueId(), this.configuration.map().normalizedMapId(maps.get(0).id));
                map = maps.get(0);
            } else {
                this.setupMapSelection.remove(player.getUniqueId());
                this.message(player, this.configuration.language().commandMessageSetupMapNoSelection);
                return null;
            }
        }

        if (requireSetupEnabled && !map.arenaSetupEnabled) {
            if (this.setupEditModePlayers.contains(player.getUniqueId()))
                return this.mutableSetupMap(map);

            this.message(player, this.configuration.language().commandMessageSetupMapLocked);
            return null;
        }

        return this.mutableSetupMap(map);
    }

    private @Nullable Location setupTeleportTarget(
            @NotNull Player player,
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (!map.arenaCheckpoints.isEmpty()) {
            Checkpoint checkpoint = map.arenaCheckpoints.get(map.arenaCheckpoints.size() - 1);
            if (checkpoint.spawn() != null)
                return checkpoint.spawn();
        }

        if (map.arenaWaitingLobbyLocation != null)
            return map.arenaWaitingLobbyLocation;

        if (map.world != null && !map.world.isBlank()) {
            World world = this.plugin.getServer().getWorld(map.world);
            if (world != null)
                return world.getSpawnLocation().toCenterLocation();
        }

        return player.getLocation();
    }

    private void joinPlayerToMap(
            @NotNull Player target,
            @NotNull String mapId,
            @Nullable CommandSender actor
    ) {
        if (mapId.equalsIgnoreCase("lobby") || mapId.equalsIgnoreCase("leave")) {
            // Legacy /dr join lobby is also used from ordinary worlds. A player with no
            // participation record must never receive an arena reset or a free teleport.
            this.classicVoteService.leave(target, false);
            boolean queued = this.signManager.leaveQueue(target);
            boolean leftMap = this.arenaManager.leaveCurrentMap(target, true);
            if (!leftMap && !queued && !this.arenaManager.hasPendingSnapshot(target)) {
                if (mapId.equalsIgnoreCase("lobby"))
                    this.maps(target);
                else this.message(target, this.configuration.language().chatMessageNoQueue);
                return;
            }
            if (!leftMap && this.arenaManager.hasPendingSnapshot(target)
                    && !this.arenaManager.restorePendingSnapshot(target)) {
                this.message(target, this.configuration.language().chatMessageLeavePending);
                return;
            }
            if (this.arenaManager.hasPendingSnapshot(target)) {
                this.message(target, this.configuration.language().chatMessageLeavePending);
                return;
            }
            this.message(target, leftMap
                    ? this.configuration.language().chatMessageLeaveRestored
                    : this.configuration.language().chatMessageLeaveQueue);

            if (actor != null && actor != target)
                this.message(actor, this.configuration.language().commandMessageJoinForcedLobbyActor
                        .replace("<player>", target.getName()));
            return;
        }

        ArenaManager.JoinResult result = this.arenaManager.joinMap(target, mapId);
        String content = switch (result) {
            case PREPARING -> "<aqua>正在预载赛道。请留在附近，输入 /dr leave 可取消。";
            case JOINED -> this.configuration.language().mapSelectorMapSelected.replace("<map>", mapId);
            case ALREADY_IN_MAP -> this.configuration.language().mapSelectorAlreadyJoined;
            case PLAYER_STATE_SAVE_FAILED -> this.configuration.language().commandMessageJoinStateSaveFailed;
            case PLAYER_TELEPORT_FAILED -> this.configuration.language().commandMessageJoinTeleportFailed;
            case MAP_NOT_READY -> this.configuration.language().mapSelectorMapNotReady;
            case MAP_FULL -> this.configuration.language().mapSelectorMapFull;
            case MATCH_IN_PROGRESS -> this.configuration.language().mapSelectorMapInProgress;
            case MAP_EDITING -> this.configuration.language().mapSelectorMapEditing;
            default -> this.configuration.language().mapSelectorMapUnavailable;
        };

        this.message(target, content);
        if (actor != null && actor != target)
            this.message(actor, this.configuration.language().commandMessageJoinForcedActor
                .replace("<player>", target.getName())
                .replace("<map>", mapId));
    }

    private void handleForceStartResult(
            @NotNull CommandSender sender,
            @NotNull String mapId,
            @NotNull ArenaManager.ForceStartResult result
    ) {
        String content = switch (result) {
            case STARTED -> this.configuration.language().commandMessageStartSuccess.replace("<map>", mapId);
            case MAP_UNAVAILABLE -> this.configuration.language().commandMessageStartMapUnavailable.replace("<map>", mapId);
            case NO_PLAYERS -> this.configuration.language().commandMessageStartNoPlayers.replace("<map>", mapId);
            case MATCH_ALREADY_RUNNING -> this.configuration.language().commandMessageStartAlreadyRunning.replace("<map>", mapId);
        };

        this.message(sender, content);
    }

    private void sendSetupHelpPage(
            @NotNull Player player,
            int page
    ) {
        List<String> lines = this.configuration.language().commandHelpSetupLines;
        if (lines.isEmpty())
            return;

        int pageSize = 8;
        int totalPages = (int) Math.ceil(lines.size() / (double) pageSize);
        int currentPage = Math.max(1, Math.min(page, totalPages));

        int fromIndex = (currentPage - 1) * pageSize;
        int toIndex = Math.min(lines.size(), fromIndex + pageSize);

        this.message(player, PREFIX + "<gray>设置帮助 · 第 <white>" + currentPage + "</white>/<white>" + totalPages + "</white>");

        String content = java.lang.String.join("<br>", lines.subList(fromIndex, toIndex))
                .replace("<version>", this.plugin.getDescription().getVersion());
        this.message(player, content);
    }

    private void handleForceStopResult(
            @NotNull CommandSender sender,
            @NotNull String mapId,
            @NotNull ArenaManager.ForceStopResult result
    ) {
        String content = switch (result) {
            case STOPPED -> this.configuration.language().commandMessageStopSuccess.replace("<map>", mapId);
            case MAP_UNAVAILABLE -> this.configuration.language().commandMessageStopMapUnavailable.replace("<map>", mapId);
            case ALREADY_WAITING -> this.configuration.language().commandMessageStopAlreadyWaiting.replace("<map>", mapId);
        };

        this.message(sender, content);
    }

    private String safe(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private int nextCheckpointListToken(
            @NotNull Player player
    ) {
        return this.checkpointListTokens.merge(player.getUniqueId(), 1, Integer::sum);
    }

    private boolean isCheckpointListTokenValid(
            @NotNull Player player,
            int token
    ) {
        return this.checkpointListTokens.getOrDefault(player.getUniqueId(), -1) == token;
    }

    private int nextTrapListToken(
            @NotNull Player player
    ) {
        return this.trapListTokens.merge(player.getUniqueId(), 1, Integer::sum);
    }

    private boolean isTrapListTokenValid(
            @NotNull Player player,
            int token
    ) {
        return this.trapListTokens.getOrDefault(player.getUniqueId(), -1) == token;
    }

    private void refreshWorldBackup(
            @NotNull MapConfiguration.MapDefinition map,
            @NotNull World world
    ) throws Exception {
        if (!this.arenaManager.legacyArenaWorld(world) || !world.getName().equalsIgnoreCase(map.world))
            throw new IllegalStateException("只能备份当前地图专用的副世界。");
        String worldName = world.getName();
        Path worldFolder = world.getWorldFolder().toPath().toAbsolutePath().normalize();

        World evacuationWorld = this.plugin.getServer().getWorlds().stream()
                .filter(candidate -> !candidate.getUID().equals(world.getUID()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Cannot create an offline backup because no other loaded world is available."
                ));
        Location evacuationTarget = evacuationWorld.getSpawnLocation().toCenterLocation();

        Map<UUID, Location> returnLocations = new java.util.LinkedHashMap<>();
        for (Player occupant : new ArrayList<>(world.getPlayers())) {
            returnLocations.put(occupant.getUniqueId(), occupant.getLocation().clone());
            if (!occupant.teleport(evacuationTarget))
                throw new IllegalStateException(
                        "Unable to evacuate " + occupant.getName() + " before backing up " + worldName + "."
                );
        }

        Throwable failure = null;
        try {
            if (!this.plugin.getServer().unloadWorld(world, true))
                throw new IllegalStateException("Paper refused to unload world " + worldName + " for backup.");

            if (!exists(worldFolder))
                throw new IllegalStateException("World folder disappeared after unload: " + worldFolder);

            Path path = get(this.plugin.getDataFolder().toString(), "backup/", worldName + ".zip");
            Path tempPath = get(this.plugin.getDataFolder().toString(), "backup/", worldName + ".zip.tmp");
            createDirectories(path.getParent());
            deleteIfExists(tempPath);

            try (ZipFile zipFile = new ZipFile(tempPath.toString())) {
                zipFile.addFolder(worldFolder.toFile());
            }

            try {
                java.nio.file.Files.move(tempPath, path, REPLACE_EXISTING, ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                java.nio.file.Files.move(tempPath, path, REPLACE_EXISTING);
            }
        } catch (Throwable throwable) {
            failure = throwable;
        } finally {
            World restoredWorld = this.plugin.getServer().getWorld(worldName);
            if (restoredWorld == null)
                restoredWorld = this.plugin.getServer().createWorld(new WorldCreator(worldName));

            if (restoredWorld == null) {
                IllegalStateException reloadFailure = new IllegalStateException(
                        "Unable to reload world " + worldName + " after backup."
                );
                if (failure != null)
                    reloadFailure.addSuppressed(failure);
                throw reloadFailure;
            }

            this.rebindMapWorldReferences(map, restoredWorld);
            this.configuration.map().save();
            restoredWorld.setAutoSave(false);

            for (Map.Entry<UUID, Location> entry : returnLocations.entrySet()) {
                Player occupant = this.plugin.getServer().getPlayer(entry.getKey());
                if (occupant == null)
                    continue;

                Location target = entry.getValue().clone();
                target.setWorld(restoredWorld);
                if (!occupant.teleport(target)) {
                    IllegalStateException returnFailure = new IllegalStateException(
                            "Unable to return " + occupant.getName() + " to " + worldName + " after backup."
                    );
                    if (failure != null)
                        returnFailure.addSuppressed(failure);
                    throw returnFailure;
                }
            }
        }

        if (failure instanceof Exception exception)
            throw exception;
        if (failure != null)
            throw new RuntimeException("Unexpected map backup failure.", failure);
    }

    private void saveMapWorldNow(
            @Nullable String worldName
    ) {
        if (worldName == null || worldName.isBlank())
            return;

        World world = this.plugin.getServer().getWorld(worldName);
        if (world != null)
            this.flushWorldPreservingAutosave(world);
    }

    private void flushWorldPreservingAutosave(@NotNull World world) {
        boolean previousAutoSave = world.isAutoSave();
        try {
            world.setAutoSave(true);
            world.save();
        } finally {
            world.setAutoSave(previousAutoSave);
        }
    }

    private boolean rebuildBarrierSnapshot(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (map.arenaStartBarrierBlocks.isEmpty())
            return false;

        map.arenaStartBarrierRestoreMaterials = map.arenaStartBarrierBlocks.stream()
                .map((location) -> location.getBlock().getType())
                .toList();
        return true;
    }

    private @NotNull List<String> mapIssues(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        List<String> issues = new ArrayList<>();
        final World mapWorld = map.world == null || map.world.isBlank()
                ? null
                : this.plugin.getServer().getWorld(map.world);

        if (map.world == null || map.world.isBlank()) {
            issues.add("world-not-set");
        } else {
            if (mapWorld == null)
                issues.add("world-not-loaded");

            Path backupPath = get(this.plugin.getDataFolder().toString(), "backup", map.world + ".zip");
            if (!exists(backupPath))
                issues.add("missing-backup");
        }

        if (map.arenaWaitingLobbyLocation == null) {
            issues.add("missing-waiting-lobby");
        } else if (map.arenaWaitingLobbyLocation.getWorld() == null) {
            issues.add("waiting-lobby-location-invalid");
        } else if (mapWorld != null && !this.sameWorld(map.arenaWaitingLobbyLocation, mapWorld)) {
            issues.add("waiting-lobby-wrong-world");
        }

        if (map.arenaRunnerSpawnLocations.isEmpty()) {
            issues.add("missing-runner-spawn");
        } else {
            if (map.arenaRunnerSpawnLocations.stream().anyMatch(location -> location == null || location.getWorld() == null))
                issues.add("runner-spawn-location-invalid");
            if (mapWorld != null && map.arenaRunnerSpawnLocations.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(location -> location.getWorld() != null && !this.sameWorld(location, mapWorld)))
                issues.add("runner-spawn-wrong-world");

            int requiredRunnerSpawns = this.arenaManager.requiredRunnerSpawnCapacity(map);
            if (map.arenaRunnerSpawnLocations.size() < requiredRunnerSpawns)
                issues.add("insufficient-runner-spawns(" + map.arenaRunnerSpawnLocations.size() + "/" + requiredRunnerSpawns + ")");

            long validRunnerSpawns = map.arenaRunnerSpawnLocations.stream()
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .count();
            long distinctRunnerSpawns = map.arenaRunnerSpawnLocations.stream()
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .map(this::locationBlockKey)
                    .distinct()
                    .count();
            if (distinctRunnerSpawns < validRunnerSpawns)
                issues.add("duplicate-runner-spawns");
        }

        if (map.arenaDeathSpawnLocations.isEmpty()) {
            issues.add("missing-death-spawn");
        } else {
            if (map.arenaDeathSpawnLocations.stream().anyMatch(location -> location == null || location.getWorld() == null))
                issues.add("death-spawn-location-invalid");
            if (mapWorld != null && map.arenaDeathSpawnLocations.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(location -> location.getWorld() != null && !this.sameWorld(location, mapWorld)))
                issues.add("death-spawn-wrong-world");

            int requiredDeathSpawns = this.arenaManager.requiredDeathSpawnCapacity(map);
            if (map.arenaDeathSpawnLocations.size() < requiredDeathSpawns)
                issues.add("insufficient-death-spawns(" + map.arenaDeathSpawnLocations.size() + "/" + requiredDeathSpawns + ")");

            long validDeathSpawns = map.arenaDeathSpawnLocations.stream()
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .count();
            long distinctDeathSpawns = map.arenaDeathSpawnLocations.stream()
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .map(this::locationBlockKey)
                    .distinct()
                    .count();
            if (distinctDeathSpawns < validDeathSpawns)
                issues.add("duplicate-death-spawns");
        }

        Set<String> runnerSpawnKeys = map.arenaRunnerSpawnLocations.stream()
                .filter(Objects::nonNull)
                .filter(location -> location.getWorld() != null)
                .map(this::locationBlockKey)
                .collect(Collectors.toSet());
        boolean roleSpawnOverlap = map.arenaDeathSpawnLocations.stream()
                .filter(Objects::nonNull)
                .filter(location -> location.getWorld() != null)
                .map(this::locationBlockKey)
                .anyMatch(runnerSpawnKeys::contains);
        if (roleSpawnOverlap)
            issues.add("runner-death-spawn-overlap");

        int maxPlayers = this.arenaManager.maxPlayers(map);
        int requiredPlayers = this.arenaManager.configuredRequiredPlayersToStart(map);
        if (requiredPlayers <= 0)
            issues.add("required-players-invalid");
        else if (requiredPlayers > maxPlayers)
            issues.add("required-players-exceed-max(" + requiredPlayers + "/" + maxPlayers + ")");

        if (map.arenaCheckpoints.isEmpty())
            issues.add("missing-checkpoints");

        boolean invalidCheckpointEntry = map.arenaCheckpoints.stream().anyMatch(Objects::isNull);
        if (invalidCheckpointEntry)
            issues.add("checkpoint-entry-invalid");

        boolean invalidCheckpointId = map.arenaCheckpoints.stream()
                .filter(Objects::nonNull)
                .anyMatch(checkpoint -> checkpoint.id() == null || checkpoint.id() <= 0);
        if (invalidCheckpointId)
            issues.add("checkpoint-id-invalid");

        List<Integer> validCheckpointIds = map.arenaCheckpoints.stream()
                .filter(Objects::nonNull)
                .map(Checkpoint::id)
                .filter(Objects::nonNull)
                .toList();
        if (validCheckpointIds.stream().distinct().count() < validCheckpointIds.size())
            issues.add("duplicate-checkpoint-ids");

        if (map.arenaCheckpoints.isEmpty()) {
            issues.add("finish-checkpoint-not-set");
        } else if (map.arenaFinishCheckpointId == null) {
            issues.add("finish-checkpoint-not-set");
        } else if (map.arenaCheckpoints.stream()
                .filter(Objects::nonNull)
                .noneMatch(checkpoint -> Objects.equals(checkpoint.id(), map.arenaFinishCheckpointId))) {
            issues.add("finish-checkpoint-invalid");
        } else {
            Checkpoint lastCheckpoint = map.arenaCheckpoints.get(map.arenaCheckpoints.size() - 1);
            if (lastCheckpoint == null || !Objects.equals(lastCheckpoint.id(), map.arenaFinishCheckpointId))
                issues.add("finish-checkpoint-not-last");
        }

        if (!map.arenaCheckpoints.isEmpty() && map.arenaCheckpointPoints.isEmpty())
            issues.add("missing-checkpoint-points");

        if (!map.arenaCheckpointPoints.isEmpty() && map.arenaCheckpointPoints.size() != map.arenaCheckpoints.size())
            issues.add("checkpoint-points-size-mismatch");

        if (!map.arenaCheckpointPoints.isEmpty()
                && map.arenaCheckpointPoints.stream().anyMatch(points -> points == null || points < 0))
            issues.add("checkpoint-points-invalid");

        if (!map.arenaCheckpoints.isEmpty() && map.arenaCheckpoints.stream()
                .filter(Objects::nonNull)
                .anyMatch(checkpoint ->
                        checkpoint.spawn() == null
                                || checkpoint.spawn().getWorld() == null
                                || checkpoint.locations() == null
                                || checkpoint.locations().isEmpty()
                                || checkpoint.locations().stream().anyMatch(location -> location == null || location.getWorld() == null)))
            issues.add("checkpoint-location-invalid");

        if (mapWorld != null && map.arenaCheckpoints.stream()
                .filter(Objects::nonNull)
                .anyMatch(checkpoint ->
                        (checkpoint.spawn() != null && checkpoint.spawn().getWorld() != null && !this.sameWorld(checkpoint.spawn(), mapWorld))
                                || (checkpoint.locations() != null && checkpoint.locations().stream()
                                .filter(Objects::nonNull)
                                .anyMatch(location -> location.getWorld() != null && !this.sameWorld(location, mapWorld)))))
            issues.add("checkpoint-location-wrong-world");

        List<Set<String>> checkpointRegions = map.arenaCheckpoints.stream()
                .filter(Objects::nonNull)
                .map(Checkpoint::locations)
                .filter(Objects::nonNull)
                .filter(locations -> !locations.isEmpty())
                .filter(locations -> locations.stream().allMatch(location -> location != null && location.getWorld() != null))
                .map(locations -> locations.stream()
                        .map(this::locationBlockKey)
                        .collect(Collectors.toSet()))
                .toList();
        if (checkpointRegions.stream().distinct().count() < checkpointRegions.size())
            issues.add("duplicate-checkpoint-regions");

        if (map.arenaTraps.isEmpty()) {
            issues.add("missing-traps");
        } else {
            if (map.arenaTraps.stream().anyMatch(Objects::isNull))
                issues.add("trap-entry-invalid");

            if (map.arenaTraps.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(trap -> trap.getButton() == null || trap.getButton().getWorld() == null))
                issues.add("trap-button-invalid");
            if (map.arenaTraps.stream()
                    .filter(Objects::nonNull)
                    .map(ITrap::getButton)
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .anyMatch(location -> !this.isSupportedTrapButton(location.getBlock())))
                issues.add("trap-button-not-button");
            if (map.arenaTraps.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(trap -> trap.getLocations() == null || trap.getLocations().isEmpty()
                            || trap.getLocations().stream().anyMatch(location -> location == null || location.getWorld() == null)))
                issues.add("trap-region-invalid");

            if (mapWorld != null && map.arenaTraps.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(trap ->
                            (trap.getButton() != null && trap.getButton().getWorld() != null && !this.sameWorld(trap.getButton(), mapWorld))
                                    || (trap.getLocations() != null && trap.getLocations().stream()
                                    .filter(Objects::nonNull)
                                    .anyMatch(location -> location.getWorld() != null && !this.sameWorld(location, mapWorld)))))
                issues.add("trap-location-wrong-world");

            long distinctTrapButtons = map.arenaTraps.stream()
                    .filter(Objects::nonNull)
                    .map(ITrap::getButton)
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .map(this::locationBlockKey)
                    .distinct()
                    .count();
            long validTrapButtons = map.arenaTraps.stream()
                    .filter(Objects::nonNull)
                    .map(ITrap::getButton)
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .count();
            if (distinctTrapButtons < validTrapButtons)
                issues.add("duplicate-trap-buttons");
        }

        if (map.arenaStartBarrierBlocks.isEmpty()) {
            issues.add("missing-start-barrier");
        } else {
            if (map.arenaStartBarrierBlocks.stream().anyMatch(location -> location == null || location.getWorld() == null))
                issues.add("barrier-location-invalid");
            if (mapWorld != null && map.arenaStartBarrierBlocks.stream()
                    .filter(Objects::nonNull)
                    .anyMatch(location -> location.getWorld() != null && !this.sameWorld(location, mapWorld)))
                issues.add("barrier-location-wrong-world");
        }

        if (!map.arenaStartBarrierBlocks.isEmpty()) {
            long validBarrierBlocks = map.arenaStartBarrierBlocks.stream()
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .count();
            long distinctBarrierBlocks = map.arenaStartBarrierBlocks.stream()
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .map(this::locationBlockKey)
                    .distinct()
                    .count();
            if (distinctBarrierBlocks < validBarrierBlocks)
                issues.add("duplicate-barrier-blocks");
        }

        if (!map.arenaStartBarrierBlocks.isEmpty() && map.arenaStartBarrierRestoreMaterials.size() != map.arenaStartBarrierBlocks.size())
            issues.add("barrier-restore-size-mismatch");

        if (!map.arenaStartBarrierRestoreMaterials.isEmpty()
                && map.arenaStartBarrierRestoreMaterials.stream().anyMatch(Objects::isNull))
            issues.add("barrier-restore-material-invalid");

        if (map.teleportPads != null && map.teleportPads.stream().anyMatch(pad ->
                pad == null
                        || pad.padLocation() == null
                        || pad.padLocation().getWorld() == null
                        || pad.teleportLocation() == null
                        || pad.teleportLocation().getWorld() == null))
            issues.add("teleport-pad-location-invalid");

        if (mapWorld != null && map.teleportPads != null && map.teleportPads.stream()
                .filter(Objects::nonNull)
                .anyMatch(pad ->
                        (pad.padLocation() != null && pad.padLocation().getWorld() != null && !this.sameWorld(pad.padLocation(), mapWorld))
                                || (pad.teleportLocation() != null && pad.teleportLocation().getWorld() != null && !this.sameWorld(pad.teleportLocation(), mapWorld))))
            issues.add("teleport-pad-wrong-world");

        if (map.teleportPads != null && map.teleportPads.stream()
                .filter(Objects::nonNull)
                .anyMatch(pad -> pad.padLocation() != null
                        && pad.padLocation().getWorld() != null
                        && !pad.padLocation().getBlock().getType().name().endsWith("_PRESSURE_PLATE")))
            issues.add("teleport-pad-source-not-pressure-plate");

        if (map.teleportPads != null) {
            long validTeleportSources = map.teleportPads.stream()
                    .filter(Objects::nonNull)
                    .map(TeleportPad::padLocation)
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .count();
            long distinctTeleportSources = map.teleportPads.stream()
                    .filter(Objects::nonNull)
                    .map(TeleportPad::padLocation)
                    .filter(Objects::nonNull)
                    .filter(location -> location.getWorld() != null)
                    .map(this::locationBlockKey)
                    .distinct()
                    .count();
            if (distinctTeleportSources < validTeleportSources)
                issues.add("duplicate-teleport-pad-sources");

            if (map.teleportPads.stream()
                    .filter(Objects::nonNull)
                    .filter(pad -> pad.padLocation() != null && pad.padLocation().getWorld() != null)
                    .filter(pad -> pad.teleportLocation() != null && pad.teleportLocation().getWorld() != null)
                    .anyMatch(pad -> this.locationBlockKey(pad.padLocation())
                            .equals(this.locationBlockKey(pad.teleportLocation()))))
                issues.add("teleport-pad-noop");
        }

        if (map.arenaSetupEnabled)
            issues.add("setup-enabled");

        return issues.stream().distinct().collect(Collectors.toList());
    }

    private @NotNull String locationBlockKey(
            @NotNull Location location
    ) {
        String worldKey = location.getWorld() == null
                ? "unresolved"
                : location.getWorld().getUID().toString();
        return worldKey + ":" + location.getBlockX() + ":" + location.getBlockY() + ":" + location.getBlockZ();
    }

    private boolean sameWorld(
            @NotNull Location location,
            @NotNull World world
    ) {
        return location.getWorld() != null
                && location.getWorld().getUID().equals(world.getUID());
    }

    private @NotNull List<String> mapPromotionIssues(
            @NotNull MapConfiguration.MapDefinition map,
            boolean requireBackup
    ) {
        List<String> issues = this.mapIssues(map).stream()
                .filter((issue) -> {
                    if (issue.startsWith("insufficient-runner-spawns(")
                            || issue.startsWith("insufficient-death-spawns(")
                            || issue.startsWith("required-players-exceed-max("))
                        return true;

                    if (issue.equals("duplicate-runner-spawns")
                            || issue.equals("duplicate-death-spawns")
                            || issue.equals("runner-death-spawn-overlap"))
                        return true;

                    return switch (issue) {
                        case "world-not-set",
                             "world-not-loaded",
                             "missing-waiting-lobby",
                             "waiting-lobby-location-invalid",
                             "waiting-lobby-wrong-world",
                             "missing-runner-spawn",
                             "runner-spawn-location-invalid",
                             "runner-spawn-wrong-world",
                             "missing-death-spawn",
                             "death-spawn-location-invalid",
                             "death-spawn-wrong-world",
                             "required-players-invalid",
                             "missing-checkpoints",
                             "finish-checkpoint-not-set",
                             "finish-checkpoint-invalid",
                             "finish-checkpoint-not-last",
                             "checkpoint-entry-invalid",
                             "checkpoint-id-invalid",
                             "duplicate-checkpoint-ids",
                             "missing-checkpoint-points",
                             "checkpoint-points-size-mismatch",
                             "checkpoint-points-invalid",
                             "checkpoint-location-invalid",
                             "checkpoint-location-wrong-world",
                             "duplicate-checkpoint-regions",
                             "missing-traps",
                             "trap-entry-invalid",
                             "trap-button-invalid",
                             "trap-button-not-button",
                             "trap-region-invalid",
                             "trap-location-wrong-world",
                             "duplicate-trap-buttons",
                             "missing-start-barrier",
                             "barrier-location-invalid",
                             "barrier-location-wrong-world",
                             "duplicate-barrier-blocks",
                             "barrier-restore-size-mismatch",
                             "barrier-restore-material-invalid",
                             "teleport-pad-location-invalid",
                             "teleport-pad-wrong-world",
                             "teleport-pad-source-not-pressure-plate",
                             "duplicate-teleport-pad-sources",
                             "teleport-pad-noop" -> true;
                        case "missing-backup" -> requireBackup;
                        default -> false;
                    };
                })
                .collect(Collectors.toCollection(ArrayList::new));

        if (map.world == null || map.world.isBlank())
            issues.add("world-not-set");

        return issues.stream().distinct().toList();
    }

    private void sendMapStatus(
            @NotNull Player player,
            @NotNull MapConfiguration.MapDefinition map,
            boolean includeIssueLine
    ) {
        List<String> issues = this.mapIssues(map);
        String mapId = this.configuration.map().normalizedMapId(this.safe(map.id));
        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeByMapId(mapId);

        String state = runtime == null ? "RUNTIME_MISSING" : runtime.arena().getGameState().name();
        int players = runtime == null ? 0 : runtime.arena().getUsers().size();
        int maxPlayers = this.arenaManager.maxPlayers(map);
        String setup = map.arenaSetupEnabled ? "setup-enabled" : "setup-disabled";
        String health = issues.isEmpty() ? "healthy" : "issues(" + issues.size() + ")";

        this.message(player, this.configuration.language().commandMessageSetupMapStatusLine
                .replace("<map>", this.safe(map.id))
                .replace("<state>", state)
                .replace("<players>", String.valueOf(players))
                .replace("<maxPlayers>", String.valueOf(maxPlayers))
                .replace("<setup>", setup)
                .replace("<health>", health));

        if (includeIssueLine && !issues.isEmpty())
            this.message(player, this.configuration.language().commandMessageSetupMapStatusIssues
                    .replace("<issues>", String.join(", ", issues)));
    }

        private void rebindMapWorldReferences(
            @NotNull MapConfiguration.MapDefinition map,
            @NotNull World world
        ) {
        if (map.arenaWaitingLobbyLocation != null)
            map.arenaWaitingLobbyLocation = this.withWorld(map.arenaWaitingLobbyLocation, world);

        map.arenaRunnerSpawnLocations = map.arenaRunnerSpawnLocations.stream()
            .map((location) -> this.withWorld(location, world))
            .collect(Collectors.toCollection(ArrayList::new));

        map.arenaDeathSpawnLocations = map.arenaDeathSpawnLocations.stream()
            .map((location) -> this.withWorld(location, world))
            .collect(Collectors.toCollection(ArrayList::new));

        map.arenaStartBarrierBlocks = map.arenaStartBarrierBlocks.stream()
            .map((location) -> this.withWorld(location, world))
            .collect(Collectors.toCollection(ArrayList::new));

        map.arenaCheckpoints = map.arenaCheckpoints.stream()
            .map((checkpoint) -> new Checkpoint(
                checkpoint.id(),
                this.withWorld(checkpoint.spawn(), world),
                checkpoint.locations().stream().map((location) -> this.withWorld(location, world)).toList(),
                checkpoint.name()
            ))
            .collect(Collectors.toCollection(ArrayList::new));

        map.teleportPads = map.teleportPads.stream()
            .map((teleportPad) -> new TeleportPad(
                this.withWorld(teleportPad.padLocation(), world),
                this.withWorld(teleportPad.teleportLocation(), world)
            ))
            .collect(Collectors.toCollection(ArrayList::new));

        map.arenaTraps.forEach((trap) -> {
            trap.setButton(this.withWorld(trap.getButton(), world));
            List<Location> trapLocations = trap.getLocations() == null ? List.of() : trap.getLocations();
            trap.setLocations(trapLocations.stream()
                    .filter(Objects::nonNull)
                    .map((location) -> this.withWorld(location, world))
                    .toList());
        });
        }

        private @Nullable Location withWorld(
            @Nullable Location location,
            @NotNull World world
        ) {
        if (location == null)
            return null;

        Location clone = location.clone();
        clone.setWorld(world);
        return clone;
        }

    private void ensureMutableSetupCollections(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        map.arenaRunnerSpawnLocations = new ArrayList<>(map.arenaRunnerSpawnLocations == null ? List.of() : map.arenaRunnerSpawnLocations);
        map.arenaDeathSpawnLocations = new ArrayList<>(map.arenaDeathSpawnLocations == null ? List.of() : map.arenaDeathSpawnLocations);
        map.arenaCheckpoints = new ArrayList<>(map.arenaCheckpoints == null ? List.of() : map.arenaCheckpoints);
        map.arenaCheckpointPoints = new ArrayList<>(map.arenaCheckpointPoints == null ? List.of() : map.arenaCheckpointPoints);
        map.arenaTraps = new ArrayList<>(map.arenaTraps == null ? List.of() : map.arenaTraps);
        map.teleportPads = new ArrayList<>(map.teleportPads == null ? List.of() : map.teleportPads);
        map.arenaStartBarrierBlocks = new ArrayList<>(map.arenaStartBarrierBlocks == null ? List.of() : map.arenaStartBarrierBlocks);
        map.arenaStartBarrierRestoreMaterials = new ArrayList<>(map.arenaStartBarrierRestoreMaterials == null ? List.of() : map.arenaStartBarrierRestoreMaterials);
    }

    private @NotNull MapConfiguration.MapDefinition mutableSetupMap(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        this.ensureMutableSetupCollections(map);
        this.normalizeCheckpointIds(map);
        return map;
    }

    private void normalizeCheckpointIds(@NotNull MapConfiguration.MapDefinition map) {
        pl.mrstudios.deathrun.arena.checkpoint.CheckpointOrder.normalize(map);
    }

    private int displayCheckpointNumber(
            @NotNull MapConfiguration.MapDefinition map,
            int checkpointId
    ) {
        for (int i = 0; i < map.arenaCheckpoints.size(); i++) {
            if (map.arenaCheckpoints.get(i).id() == checkpointId)
                return i + 1;
        }

        return checkpointId;
    }

}
