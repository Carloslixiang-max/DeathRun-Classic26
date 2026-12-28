package flow;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.*;
import org.bukkit.plugin.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.*;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.util.Vector;
import pl.mrstudios.deathrun.arena.*;
import pl.mrstudios.deathrun.arena.listener.ArenaCheckpointReachedListener;
import pl.mrstudios.deathrun.arena.win.WinMapManager;
import pl.mrstudios.deathrun.classic.death.*;
import pl.mrstudios.deathrun.classic.playtest.PlaytestTraceService;
import pl.mrstudios.deathrun.classic.strafe.ClassicStrafeService;
import pl.mrstudios.deathrun.classic.vote.ClassicVoteService;
import pl.mrstudios.deathrun.config.Configuration;
import pl.mrstudios.deathrun.config.impl.*;
import pl.mrstudios.deathrun.plugin.Entrypoint;
import pl.mrstudios.deathrun.reward.RewardService;

import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiFunction;
import java.util.logging.Logger;

import static pl.mrstudios.deathrun.api.arena.enums.GameState.*;
import static pl.mrstudios.deathrun.api.arena.user.enums.Role.*;

/** CI-only: real Paper registries, blocks and production services; simulated Player interfaces.
 * No network clients, physics, rendered HUD, or human acceptance are claimed.
 * This separate plugin is excluded from the production JAR and release artifact.
 */
public final class FlowSmokePlugin extends JavaPlugin {
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender) || (args.length < 1 || args.length > 2) || !Bukkit.getOnlinePlayers().isEmpty())
            return false;
        try {
            var deathrun = (Entrypoint) Bukkit.getPluginManager().getPlugin("DeathRun");
            var runtime = deathrun.getArenaManager().runtimeByMapId(args[0]);
            if (runtime == null || !runtime.arena().getUsers().isEmpty()) throw new AssertionError("map not idle");
            if (command.getName().equals("round-smoke"))
                new RoundSetupSmoke().run(this, deathrun, args[0], args.length==2 && args[1].equals("verify"));
            else if (command.getName().equals("mob-smoke"))
                new MobSmoke().start(this, deathrun.getArenaManager(), runtime);
            else
                new Simulation(this, runtime.map()).run();
        } catch (Throwable failure) {
            getLogger().log(java.util.logging.Level.SEVERE, (command.getName().equals("mob-smoke") ? "[DR-MOB] FAIL" : command.getName().equals("round-smoke") ? "[DR-SETUP] FAIL" : "[DR-FLOW] FAIL"), failure);
        }
        return true;
    }

    static final class Simulation {
        final FlowSmokePlugin owner;
        final Server real = Bukkit.getServer();
        final Map<UUID, Actor> actors = new LinkedHashMap<>();
        final List<Runnable> timers = new ArrayList<>();
        final MapConfiguration.MapDefinition map;
        final Arena arena;
        final ArenaManager manager;
        final ArenaServiceRunnable round;
        final Plugin plugin;
        final Server server;
        final Configuration configuration;
        final WinMapManager wins;
        final RewardService rewards;
        final PlaytestTraceService trace;
        final ArenaCheckpointReachedListener checkpoints;
        final DeathRunDeathService deaths;
        final Path data;
        int checks;
        java.util.function.Consumer<org.bukkit.event.Event> eventHook = event -> {};
        java.util.function.Consumer<Player> finishRewardHook = player -> {};
        final java.util.List<pl.mrstudios.deathrun.arena.checkpoint.Checkpoint> originalCheckpoints;

        Simulation(FlowSmokePlugin owner, MapConfiguration.MapDefinition map) throws Exception {
            this.owner = owner; this.map = map; this.originalCheckpoints=map.arenaCheckpoints;
            data = Files.createTempDirectory(owner.getDataFolder().toPath().toAbsolutePath().getParent(), "flow-smoke-");
            Logger quiet = Logger.getLogger("flow-smoke-isolated"); quiet.setUseParentHandlers(false);
            var pluginManager = proxy(PluginManager.class, (method, args) -> {
                if (method.getName().equals("callEvent")) {
                    eventHook.accept((org.bukkit.event.Event) args[0]); return null;
                } // isolated event bus with explicit fault hooks; no live listeners
                return invoke(real.getPluginManager(), method, args);
            });
            var scheduler = proxy(BukkitScheduler.class, (method, args) -> {
                if (method.getName().startsWith("runTask")) {
                    if (args.length > 1 && args[1] instanceof Runnable task) timers.add(task);
                    return proxy(BukkitTask.class, (m,a) -> defaultValue(m.getReturnType()));
                }
                return invoke(real.getScheduler(), method, args);
            });
            server = proxy(Server.class, (method, args) -> switch (method.getName()) {
                case "getPlayer", "getPlayerExact" -> {
                    Actor actor = actors.values().stream().filter(a -> a.id.equals(args[0]) || a.name.equals(args[0])).findFirst().orElse(null);
                    yield actor == null || !actor.online ? null : actor.player;
                }
                case "getOnlinePlayers" -> actors.values().stream().filter(a -> a.online).map(a -> a.player).toList();
                case "getPluginManager" -> pluginManager;
                case "getScheduler" -> scheduler;
                default -> invoke(real, method, args);
            });
            plugin = proxy(Plugin.class, (method,args) -> switch (method.getName()) {
                case "getServer" -> server;
                case "getDataFolder" -> data.toFile();
                case "getLogger" -> quiet;
                case "getName" -> "DeathRun";
                default -> invoke(owner, method, args);
            });
            var settings = new PluginConfiguration();
            var language = new LanguageConfiguration(); language.arenaScoreboardEnabled = false;
            var maps = new pl.mrstudios.deathrun.config.ConfigurationFactory(data).produce(MapConfiguration.class,"map.yml");
            maps.maps = new ArrayList<>(List.of(map));
            configuration = new Configuration(settings, language, maps);
            wins = new WinMapManager() {
                @Override public void giveWinMap(Player player, java.awt.image.BufferedImage image, int place, int time) {}
                @Override public void giveLoseMap(Player player, java.awt.image.BufferedImage image, int count) {}
            }; // result artwork needs actual clients; gameplay, score and exit inventory remain real
            rewards = new RewardService(plugin, configuration) {
                @Override public void rewardRunnerFinish(Player player, String mapId, int position) {
                    super.rewardRunnerFinish(player, mapId, position);
                    finishRewardHook.accept(player);
                }
            };
            arena = new Arena(map.id);
            manager = new ArenaManager(plugin, server, configuration, wins, rewards) {
                @Override public JoinResult joinMap(Player player, String id) {
                    JoinResult result=super.joinMap(player,id); bindActors(); return result;
                }
                @Override public int applyQueuedPlayersForMapStart(String id) {
                    int count=super.applyQueuedPlayersForMapStart(id); bindActors(); return count;
                }
            };
            round = new ArenaServiceRunnable(arena, map, manager, wins, rewards, plugin, server, configuration);
            @SuppressWarnings("unchecked") var runtimes = (Map<String,ArenaManager.ArenaRuntime>) field(manager, "runtimesByMapId");
            runtimes.put(map.id, new ArenaManager.ArenaRuntime(map.id, map, arena, round));
            trace = new PlaytestTraceService(plugin, manager);
            checkpoints = new ArenaCheckpointReachedListener(manager, plugin, server, configuration, wins, rewards, trace);
            deaths = new DeathRunDeathService(manager, plugin, server, configuration, wins);
        }

        void run() throws Exception {
            // Keep the real Bukkit server singleton: Paper item APIs require CraftServer.
            // Only this isolated arena's User handles resolve the simulated Player interfaces.
            Map<Location, org.bukkit.block.data.BlockData> barriers = new LinkedHashMap<>();
            for (Location block : map.arenaStartBarrierBlocks) barriers.put(block, block.getBlock().getBlockData().clone());
            try {
                check(manager.isMapConfigured(map), "real map ready");
                check(map.name.equals("To Bee Or Not To Bee"), "English map name");
                DetailSmoke.setup(this);
                // CI has already exercised exact courtyard migration and custom-location preservation.
                Actor first = actor();
                var vote = new ClassicVoteService(plugin, configuration, manager);
                vote.open(first.player);
                check(first.opened != null && ClassicVoteService.isClassicVoteInventory(first.opened), "vote opens");
                check(first.opened.getItem(10) != null && first.opened.getItem(16) != null, "map and Random choices");
                vote.handleClick(first.player, first.opened.getItem(16));
                check(vote.votesFor(ClassicVoteService.RANDOM) == 1, "Random vote recorded once");
                var finish = ClassicVoteService.class.getDeclaredMethod("finishVote"); finish.setAccessible(true); finish.invoke(vote);
                waiting(first);
                check(first.location.equals(map.arenaWaitingLobbyLocation), "voted join reaches waiting lobby");
                check(!first.location.equals(map.arenaRunnerSpawnLocations.getFirst()), "waiting differs from race spawn");
                DetailSmoke.pad(this,first,false,"waiting");
                var signs = new pl.mrstudios.deathrun.arena.sign.SignManager(plugin, manager, configuration);
                manager.setSignManager(signs);
                Actor queued=actor();
                check(signs.queuePlayerToMap(queued.player,map.id), "sign queues player");
                check(queued.location.equals(map.arenaWaitingLobbyLocation) && manager.runtimeForPlayer(queued.player)==null, "queue waits in lobby before promotion");
                new pl.mrstudios.deathrun.arena.listener.ArenaPlayerQuitListener(manager, trace)
                        .onPlayerQuit(new org.bukkit.event.player.PlayerQuitEvent(queued.player, (String)null));
                queued.online=false;
                check(signs.queuedPlayersCount(map.id)==0 && manager.hasPendingSnapshot(queued.player), "queued disconnect retains recovery journal");
                queued.online=true;
                new pl.mrstudios.deathrun.arena.listener.ArenaPlayerJoinListener(manager, trace, configuration)
                        .onPlayerJoin(new org.bukkit.event.player.PlayerJoinEvent(queued.player, (String)null));
                restored(queued);
                check(signs.queuePlayerToMap(queued.player,map.id), "queue after reconnect");
                check(manager.applyQueuedPlayersForMapStart(map.id)==1, "queue promotes once"); waiting(queued);
                var exit=new pl.mrstudios.deathrun.arena.listener.ArenaClickItemListener(manager, signs, configuration);
                var exitEvent=new org.bukkit.event.player.PlayerInteractEvent(queued.player,
                        org.bukkit.event.block.Action.RIGHT_CLICK_AIR, queued.items[8], null,
                        org.bukkit.block.BlockFace.SELF, EquipmentSlot.HAND);
                exit.onStepOnBlockEffect(exitEvent);
                check(exitEvent.isCancelled() && manager.runtimeForPlayer(queued.player)==null, "right-click exit bed leaves room");
                restored(queued); join(queued);
                check(manager.applyQueuedPlayersForMapStart(map.id)==0, "queue promotion idempotent");
                for (int i=2; i<10; i++) join(actor());
                round.run(); check(arena.getGameState()==WAITING, "10 players do not auto-start");
                Actor eleventh=actor(); join(eleventh); round.run();
                check(arena.getGameState()==STARTING, "11 players start countdown");
                check(manager.leaveCurrentMap(eleventh.player,true), "player leaves during countdown"); restored(eleventh);
                round.run(); check(arena.getGameState()==WAITING, "10 players cancel countdown");
                for (Actor actor: active()) waiting(actor);
                check(round.startingTimerForDisplay()==31, "cancel resets countdown");
                join(eleventh);
                while(arena.getUsers().size()<22) join(actor());
                check(manager.joinMap(first.player,map.id)==ArenaManager.JoinResult.ALREADY_IN_MAP, "repeat join full room is idempotent");
                Actor overflow=actor();
                check(manager.joinMap(overflow.player,map.id)==ArenaManager.JoinResult.MAP_FULL, "23rd player rejected"); restored(overflow);
                for(Actor actor:active()) actor.velocity=new Vector(.7,-2,.4);
                round.run(); for(int i=0;i<31;i++) round.run();
                check(arena.getGameState()==PLAYING, "countdown enters PLAYING");
                check(arena.getRunners().size()==20 && arena.getDeaths().size()==2, "20 Runner + 2 Death");
                Actor runner=forPlayer(arena.getRunners().getFirst().asBukkit());
                var user=arena.getUser(runner.player);
                check(user.getLives()==10 && user.getCheckpoint().id()==0, "10 lives and initial start checkpoint");
                check(runner.velocity.lengthSquared()==0 && runner.location.equals(user.getCheckpoint().spawn()), "start clears old movement and stores exact initial respawn");
                check(map.arenaRunnerSpawnLocations.contains(runner.location), "Runner starts on race grid");
                var strafe=new ClassicStrafeService(plugin);
                check(strafe.directionOf(runner.items[3])==ClassicStrafeService.Direction.LEFT
                        && strafe.directionOf(runner.items[4])==ClassicStrafeService.Direction.BACK
                        && strafe.directionOf(runner.items[5])==ClassicStrafeService.Direction.RIGHT, "Strafe slots 4/5/6");
                Actor death=forPlayer(arena.getDeaths().getFirst().asBukkit());
                var nav=new DeathNavigatorService(plugin);
                check(nav.actionOf(death.items[0])==DeathNavigatorService.Action.PREVIOUS
                        && nav.actionOf(death.items[4])==DeathNavigatorService.Action.JUMP
                        && nav.actionOf(death.items[8])==DeathNavigatorService.Action.NEXT, "Death slots 1/5/9");
                for(int slot:new int[]{1,2,3,5,6,7}) check(nav.actionOf(death.items[slot])==DeathNavigatorService.Action.ACTIVATE,"Death activation slot "+slot);
                var handle=manager.runtimeForPlayer(death.player);
                check(nav.previous(death.player,handle)==22 && nav.next(death.player,handle)==0,"Death navigation wraps 23 traps");
                death.velocity=new Vector(.8,-2,.6); death.fallDistance=8;
                check(nav.jump(death.player,handle),"Death Jumper reaches safe control landing");
                check(death.velocity.lengthSquared()==0 && death.fallDistance==0,"Death Jumper clears stale movement and fall distance");
                var deathControls=new pl.mrstudios.deathrun.arena.listener.DeathNavigatorListener(manager,plugin,server,configuration,trace);
                deathControls.onInteract(new org.bukkit.event.player.PlayerInteractEvent(death.player,
                        org.bukkit.event.block.Action.RIGHT_CLICK_AIR,death.items[8],null,
                        org.bukkit.block.BlockFace.SELF,EquipmentSlot.OFF_HAND));
                check(nav.selectedIndex(death.player,handle)==0,"offhand event cannot double-advance Death selection");
                deathControls.onInteract(new org.bukkit.event.player.PlayerInteractEvent(death.player,
                        org.bukkit.event.block.Action.RIGHT_CLICK_AIR,death.items[8],null,
                        org.bukkit.block.BlockFace.SELF,EquipmentSlot.HAND));
                check(nav.selectedIndex(death.player,handle)==1,"main-hand Death control remains available");
                nav.previous(death.player,handle);
                DetailSmoke.pad(this,runner,false,"start barrier");
                var strafeListener=new pl.mrstudios.deathrun.arena.listener.ClassicStrafeListener(manager,plugin,trace);
                strafeListener.onInteract(new org.bukkit.event.player.PlayerInteractEvent(runner.player,
                        org.bukkit.event.block.Action.RIGHT_CLICK_AIR, runner.items[3], null,
                        org.bukkit.block.BlockFace.SELF, EquipmentSlot.HAND));
                check(strafe.remainingMillis(runner.player,ClassicStrafeService.Direction.LEFT)==0,"Strafe input blocked before barrier release");
                var swap=new org.bukkit.event.player.PlayerSwapHandItemsEvent(runner.player,runner.items[3],runner.items[4]);
                new pl.mrstudios.deathrun.arena.listener.ArenaInventoryActionListener(manager,plugin).onPlayerItemSwap(swap);
                check(swap.isCancelled(), "arena tool swap blocked");
                check(deaths.killRunner(runner.player,DeathRunDeathCause.values()[0])==null,"no death before barrier release");
                for(int i=0;i<9;i++) round.run(); check(arena.getRemainingTime()==300,"barrier countdown preserves game time");
                round.run(); check(round.barrierTimerForDisplay()==0 && arena.getRemainingTime()==299,"barrier releases and timer starts");
                DetailSmoke.pad(this,runner,true,"Runner");
                DetailSmoke.pad(this,death,true,"Death");
                var oldVelocity=runner.velocity.clone();
                strafeListener.onInteract(new org.bukkit.event.player.PlayerInteractEvent(runner.player,
                        org.bukkit.event.block.Action.RIGHT_CLICK_AIR,runner.items[3],null,
                        org.bukkit.block.BlockFace.SELF,EquipmentSlot.OFF_HAND));
                check(strafe.remainingMillis(runner.player,ClassicStrafeService.Direction.LEFT)==0
                        && runner.velocity.equals(oldVelocity),"offhand Strafe event cannot consume cooldown or change motion");
                var floor=runner.location.clone().add(0,-1,0).getBlock();
                var floorData=floor.getBlockData().clone();
                try {
                    floor.setType(Material.EMERALD_BLOCK,false);
                    new pl.mrstudios.deathrun.arena.listener.ArenaBlockEffectListener(manager,configuration)
                            .onStepOnBlockEffect(new PlayerMoveEvent(runner.player,runner.location.clone().add(-1,0,0),runner.location.clone()));
                    var jump=runner.effects.get(org.bukkit.potion.PotionEffectType.JUMP_BOOST);
                    check(jump!=null && jump.getDuration()==200 && jump.getAmplifier()==6,"jump block lasts 10 seconds with original height");
                } finally { floor.setBlockData(floorData,false); }
                check(strafe.activate(runner.player,ClassicStrafeService.Direction.LEFT),"Left Strafe activates");
                check(!strafe.activate(runner.player,ClassicStrafeService.Direction.LEFT),"Left rejects cooldown spam");
                check(strafe.activate(runner.player,ClassicStrafeService.Direction.BACK) && strafe.activate(runner.player,ClassicStrafeService.Direction.RIGHT),"Back/Right independent cooldowns");
                check(Math.abs(runner.velocity.getY()-.30)<1e-9 && Math.abs(Math.hypot(runner.velocity.getX(),runner.velocity.getZ())-1.78)<1e-9,"Strafe velocity fixed");
                check(deaths.killRunner(runner.player,DeathRunDeathCause.values()[0]).remainingLives()==9,"first death costs one life");
                check(runner.location.equals(user.getCheckpoint().spawn()),"death before CP respawns at Runner start");
                check(deaths.killRunner(runner.player,DeathRunDeathCause.values()[0])==null,"duplicate hazard debounced");
                for(int remaining=8;remaining>=0;remaining--) {
                    DeathRunDeathService.clearPlayer(runner.id); // advance debounce without changing gameplay time
                    var result=deaths.killRunner(runner.player,DeathRunDeathCause.values()[0]);
                    check(result.remainingLives()==remaining && result.eliminated()==(remaining==0),"ten-life budget, remaining="+remaining);
                }
                check(user.getRole()==SPECTATOR && runner.allowFlight,"zero lives becomes spectator");
                DetailSmoke.pad(this,runner,false,"eliminated spectator");
                check(strafe.remainingMillis(runner.player,ClassicStrafeService.Direction.LEFT)==0,"elimination clears cooldown");
                waitingBed(runner);
                Actor finisher=forPlayer(arena.getRunners().getFirst().asBukkit());
                var finishing=arena.getUser(finisher.player);
                touch(finisher,map.arenaCheckpoints.size()-1);
                check(finishing.getCheckpoint().id()==0 && arena.getFinishedRuns()==0,"finish shortcut rejected");
                int expectedPoints=0;
                for(int i=0;i<map.arenaCheckpoints.size();i++) {
                    int lives=finishing.getLives();
                    if(i==0) {
                        Location gate=map.arenaCheckpoints.get(0).locations().getFirst().clone().add(.5,0,.5);
                        finisher.location=gate.clone();
                        var portal=new org.bukkit.event.player.PlayerPortalEvent(finisher.player,gate,gate);
                        portal.setCancelled(true); checkpoints.onPlayerPortal(portal);
                    } else touch(finisher,i);
                    check(finishing.getCheckpoint().id().equals(map.arenaCheckpoints.get(i).id()),"ordered checkpoint "+i);
                    expectedPoints+=map.arenaCheckpointPoints.get(i);
                    if(i<map.arenaCheckpoints.size()-1) {
                        check(finishing.getLives()==lives+2,"normal checkpoint awards 2 lives");
                        int points=finishing.getRoundPoints(); touch(finisher,i);
                        check(finishing.getRoundPoints()==points && finishing.getLives()==lives+2,"checkpoint revisit gives no reward");
                        if(i==0) {
                            int before=finishing.getLives(); DeathRunDeathService.clearPlayer(finisher.id);
                            check(manager.resumeRunnerAfterVanillaRespawn(finisher.player),"vanilla respawn resumes match instead of leaving");
                            check(finishing.getLives()==before-1 && finisher.location.equals(finishing.getCheckpoint().spawn()),"vanilla respawn uses checkpoint and charges one life");
                            check(manager.runtimeForPlayer(finisher.player)!=null,"respawn retains arena ownership");
                        }
                    } else check(finishing.getLives()==lives,"finish gives no extra 2 lives");
                }
                expectedPoints+=finishing.getLives();
                check(arena.getFinishedRuns()==1 && finishing.getRoundPoints()==expectedPoints,"finish converts remaining lives into points");
                check(arena.getRemainingTime()==60 && finishing.getRole()==SPECTATOR,"first finish clamps remaining time to 60");
                waitingBed(finisher); touch(finisher,map.arenaCheckpoints.size()-1);
                check(arena.getFinishedRuns()==1,"duplicate finish rejected");
                verifyRespawnAndFinishCallbacks();
                Actor late=actor(); check(manager.joinMap(late.player,map.id)==ArenaManager.JoinResult.MATCH_IN_PROGRESS,"mid-game join blocked");
                for(int i=0;i<60;i++) round.run(); check(arena.getGameState()==ENDING,"timer expires into ENDING");
                DetailSmoke.pad(this,death,false,"ending");
                for(Actor actor:active()) waitingBed(actor);
                for(int i=0;i<15;i++) round.run();
                check(arena.getGameState()==WAITING && arena.getUsers().isEmpty(),"settlement returns empty room to WAITING");
                for(Actor actor:actors.values()) restored(actor);
                // A respawn callback from an old waiting session must not eject a rejoined player.
                join(first);
                int scheduledBefore=timers.size();
                new pl.mrstudios.deathrun.arena.listener.ArenaPlayerRespawnListener(manager,plugin)
                        .onRespawn(new org.bukkit.event.player.PlayerRespawnEvent(first.player,first.location,false));
                check(timers.size()==scheduledBefore+1,"vanilla respawn schedules one recovery callback");
                Runnable oldRespawn=timers.removeLast();
                manager.leaveCurrentMap(first.player,false); restored(first); join(first);
                var newWaitingUser=arena.getUser(first.player);
                oldRespawn.run();
                check(arena.getUser(first.player)==newWaitingUser,"old respawn callback cannot leave a new session");
                waiting(first); manager.leaveCurrentMap(first.player,false); restored(first);
                // A fresh session must reset timer, lives, points, inventory and old snapshot ownership.
                join(first); check(manager.forceStartMap(map.id)==ArenaManager.ForceStartResult.STARTED,"force-start one-player debug session");
                for(int i=0;i<4;i++) round.run();
                check(arena.getGameState()==PLAYING && arena.getRunners().size()==1 && arena.getDeaths().isEmpty(),"single-player debug start");
                check(arena.getRemainingTime()==300 && arena.getUser(first.player).getLives()==10 && arena.getUser(first.player).getRoundPoints()==0,"next round has clean counters");
                new pl.mrstudios.deathrun.arena.listener.ArenaPlayerQuitListener(manager,trace)
                        .onPlayerQuit(new org.bukkit.event.player.PlayerQuitEvent(first.player,(String)null));
                first.online=false;
                check(!manager.hasPendingSnapshot(first.player),"disconnect restores and retires snapshot");
                first.online=true;
                new pl.mrstudios.deathrun.arena.listener.ArenaPlayerJoinListener(manager,trace,configuration)
                        .onPlayerJoin(new org.bukkit.event.player.PlayerJoinEvent(first.player,(String)null));
                restored(first); round.run(); for(int i=0;i<15;i++) round.run();
                check(arena.getGameState()==WAITING,"last Runner quitting ends round");
                // A teleport hook that redirects the start must abort cleanly, never silently spawn mid-course.
                join(first);
                first.redirectSource=(map.arenaRunnerStartLocation==null ? map.arenaRunnerSpawnLocations.getFirst() : map.arenaRunnerStartLocation).clone();
                first.redirectDestination=map.arenaCheckpoints.getFirst().spawn().clone();
                manager.forceStartMap(map.id); for(int i=0;i<4;i++) round.run();
                check(arena.getGameState()==WAITING && arena.getUsers().isEmpty(),"redirected Runner start safely aborts");
                check(round.startingTimerForDisplay()==31 && round.barrierTimerForDisplay()==10,"abort resets next countdown");
                restored(first); first.redirectSource=null; first.redirectDestination=null;

                // Rejected cancellation teleport affects only that player, and restores the original snapshot.
                for(int i=0;i<11;i++) join(new ArrayList<>(actors.values()).get(i)); round.run();
                Actor leaving=active().getLast(); manager.leaveCurrentMap(leaving.player,false);
                Actor rejected=active().getFirst(); rejected.rejectTarget=map.arenaWaitingLobbyLocation.clone();
                round.run();
                check(arena.getGameState()==WAITING && manager.runtimeForPlayer(rejected.player)==null,"rejected return-to-wait teleport detaches player");
                restored(rejected); rejected.rejectTarget=null;
                for(Actor actor:new ArrayList<>(active())) manager.leaveCurrentMap(actor.player,false);
                Actor rejectedJoin=actor(); rejectedJoin.rejectTarget=map.arenaWaitingLobbyLocation.clone();
                check(manager.joinMap(rejectedJoin.player,map.id)==ArenaManager.JoinResult.PLAYER_TELEPORT_FAILED,"rejected initial waiting teleport reported");
                restored(rejectedJoin);
                owner.getLogger().info("[DR-FLOW] PASS assertions="+checks+" scenarios=vote,queue,reconnect,exit-bed,waiting,countdown-cancel,22-player-start,strafe,death,checkpoints,finish,timeout,settlement,next-round,disconnect,teleport-rejection,respawn-gate-overlap,finish-callback-exit,stale-respawn");
            } finally {
                eventHook=event -> {}; finishRewardHook=player -> {};
                map.arenaCheckpoints=originalCheckpoints;
                for(Actor actor:actors.values()) {
                    actor.online=true; actor.rejectTarget=null; actor.teleportHook=null;
                    manager.leaveCurrentMap(actor.player,false);
                    ClassicStrafeService.clearCooldowns(actor.id); DeathRunDeathService.clearPlayer(actor.id); DeathNavigatorService.clearPlayer(actor.id);
                }
                barriers.forEach((location,state)->location.getBlock().setBlockData(state));
                try(var paths=Files.walk(data)) { for(Path path:paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(path); }
            }
        }
        void verifyRespawnAndFinishCallbacks() throws Exception {
            Actor overlap=forPlayer(arena.getRunners().getFirst().asBukkit());
            var overlapUser=arena.getUser(overlap.player);
            // Deliberate setup error: CP1 respawns inside CP2's trigger. Recovery cannot award CP2.
            var cp=map.arenaCheckpoints.getFirst();
            Location nextGate=map.arenaCheckpoints.get(1).locations().getFirst().clone().add(.5,0,.5);
            var saved=new pl.mrstudios.deathrun.arena.checkpoint.Checkpoint(cp.id(),nextGate,cp.locations(),cp.name());
            overlapUser.setCheckpoint(saved);
            int lives=overlapUser.getLives(), points=overlapUser.getRoundPoints();
            overlap.teleportHook=checkpoints::onPlayerTeleport;
            DeathRunDeathService.clearPlayer(overlap.id);
            var result=deaths.killRunner(overlap.player,DeathRunDeathCause.DIRECT_DAMAGE);
            check(result!=null && result.remainingLives()==lives-1,"overlapping respawn still charges exactly one life");
            check(overlapUser.getCheckpoint()==saved && overlapUser.getRoundPoints()==points,"respawn teleport cannot award next gate");
            check(!manager.isRunnerRespawning(overlap.player),"respawn guard clears after teleport");
            // Redirect a later death to the wrong location, despite teleport returning true.
            overlap.redirectSource=nextGate.clone(); overlap.redirectDestination=map.arenaWaitingLobbyLocation.clone();
            DeathRunDeathService.clearPlayer(overlap.id);
            check(deaths.killRunner(overlap.player,DeathRunDeathCause.DIRECT_DAMAGE)==null,"redirected death teleport fails recovery");
            check(manager.runtimeForPlayer(overlap.player)==null && !manager.isRunnerRespawning(overlap.player),"redirected respawn detaches and clears guard");
            overlap.redirectSource=null; overlap.redirectDestination=null; restored(overlap);

            Actor eventExit=forPlayer(arena.getRunners().getFirst().asBukkit());
            var eventUser=arena.getUser(eventExit.player);
            eventUser.setCheckpoint(map.arenaCheckpoints.get(map.arenaCheckpoints.size()-2));
            eventHook=event -> {
                if (event instanceof pl.mrstudios.deathrun.api.arena.event.user.UserArenaFinishedEvent finished
                        && finished.getUser()==eventUser) {
                    check(eventUser.getRole()==SPECTATOR,"finish is committed before callback");
                    // Reentrant touch and then leave, as an integration listener might do.
                    touch(eventExit,map.arenaCheckpoints.size()-1);
                    manager.leaveCurrentMap(eventExit.player,false);
                }
            };
            int finishedBefore=arena.getFinishedRuns();
            try { touch(eventExit,map.arenaCheckpoints.size()-1); }
            finally { eventHook=event -> {}; }
            check(arena.getFinishedRuns()==finishedBefore+1,"finish callback cannot double-complete");
            @SuppressWarnings("unchecked") var finishOrder=(Map<String,List<UUID>>)field(rewards,"finishingOrderByMapId");
            check(finishOrder.get(map.id).contains(eventExit.id),"finish remains recorded when completion handler leaves");
            restored(eventExit);

            Actor rewardExit=forPlayer(arena.getRunners().getFirst().asBukkit());
            arena.getUser(rewardExit.player).setCheckpoint(map.arenaCheckpoints.get(map.arenaCheckpoints.size()-2));
            finishRewardHook=player -> { if(player==rewardExit.player) manager.leaveCurrentMap(player,false); };
            try { touch(rewardExit,map.arenaCheckpoints.size()-1); }
            finally { finishRewardHook=player -> {}; }
            restored(rewardExit);
        }
        void bindActors() {
            for(int i=0;i<arena.getUsers().size();i++) {
                var old=arena.getUsers().get(i);
                if(old instanceof ActorUser) continue;
                Actor actor=actors.get(old.getUniqueId());
                if(actor==null) throw new AssertionError("unknown actor");
                ActorUser bound=new ActorUser(actor);
                bound.setRole(old.getRole()); bound.setLives(old.getLives()); bound.setDeaths(old.getDeaths());
                bound.setRoundPoints(old.getRoundPoints()); bound.setEliminated(old.isEliminated());
                if(old.getCheckpoint()!=null) bound.setCheckpoint(old.getCheckpoint());
                arena.getUsers().set(i,bound);
            }
        }
        Actor actor() { Actor actor=new Actor("Flow"+actors.size(),real.getWorlds().getFirst().getSpawnLocation()); actors.put(actor.id,actor); return actor; }
        Actor forPlayer(Player player) { return actors.get(player.getUniqueId()); }
        List<Actor> active() { return arena.getUsers().stream().map(u->actors.get(u.getUniqueId())).toList(); }
        void join(Actor actor) { check(manager.joinMap(actor.player,map.id)==ArenaManager.JoinResult.JOINED,"join "+actor.name); waiting(actor); }
        void waitingBed(Actor actor) { check(actor.items[8]!=null && actor.items[8].getType()==Material.RED_BED,"exit bed "+actor.name); }
        void waiting(Actor actor) { check(actor.location.equals(map.arenaWaitingLobbyLocation),"waiting location "+actor.name); waitingBed(actor); }
        void restored(Actor actor) {
            check(actor.location.equals(actor.original),"original location restored "+actor.name);
            check(actor.mode==GameMode.SURVIVAL && actor.food==13,"original mode/hunger restored "+actor.name);
            check(actor.items[0]!=null && actor.items[0].equals(new ItemStack(Material.DIAMOND,3)),"original inventory restored "+actor.name);
            check(!manager.hasPendingSnapshot(actor.player),"journal retired "+actor.name);
        }
        void touch(Actor actor,int index) {
            Location location=map.arenaCheckpoints.get(index).locations().getFirst().clone().add(.5,0,.5);
            actor.location=location.clone();
            checkpoints.onPlayerTeleport(new PlayerTeleportEvent(actor.player, location, location));
        }
        void check(boolean value,String label) { if(!value) throw new AssertionError("step "+checks+": "+label); checks++; }
    }

    static final class ActorUser extends pl.mrstudios.deathrun.arena.user.User {
        final Actor actor;
        ActorUser(Actor actor) { super(actor.player); this.actor=actor; }
        @Override public Player asBukkit() { return actor.online ? actor.player : null; }
    }

    static final class Actor {
        final UUID id=UUID.randomUUID(); final String name;
        final Location original; Location location, rejectTarget, redirectSource, redirectDestination;
        ItemStack[] items=new ItemStack[36], armor=new ItemStack[4]; ItemStack offhand;
        final Player player; boolean online=true, allowFlight, flying;
        GameMode mode=GameMode.SURVIVAL; int food=13, held; float saturation=3, fallDistance;
        final List<String> messages=new ArrayList<>();
        Vector velocity=new Vector(); Inventory opened;
        java.util.function.Consumer<PlayerTeleportEvent> teleportHook;
        final Map<org.bukkit.potion.PotionEffectType,PotionEffect> effects=new HashMap<>();
        Actor(String name,Location original) {
            this.name=name; this.original=original.clone(); this.location=original.clone(); items[0]=new ItemStack(Material.DIAMOND,3);
            PlayerInventory inventory=proxy(PlayerInventory.class,(method,args)->switch(method.getName()) {
                case "getStorageContents" -> items.clone(); case "getArmorContents" -> armor.clone();
                case "getItemInOffHand" -> offhand; case "getHeldItemSlot" -> held;
                case "getItem" -> items[(int)args[0]];
                case "clear" -> { if(args==null || args.length==0) Arrays.fill(items,null); else items[(int)args[0]]=null; yield null; }
                case "setItem" -> { items[(int)args[0]]=(ItemStack)args[1]; yield null; }
                case "setStorageContents" -> { items=((ItemStack[])args[0]).clone(); yield null; }
                case "setArmorContents" -> { armor=((ItemStack[])args[0]).clone(); yield null; }
                case "setItemInOffHand" -> { offhand=(ItemStack)args[0]; yield null; }
                case "setHeldItemSlot" -> { held=(int)args[0]; yield null; }
                default -> defaultValue(method.getReturnType());
            });
            Scoreboard scoreboard=proxy(Scoreboard.class,(method,args)->switch(method.getName()) {
                case "getObjectives", "getTeams", "getEntries" -> Set.of(); default -> defaultValue(method.getReturnType());
            });
            player=proxy(Player.class,(method,args)->switch(method.getName()) {
                case "getDisplayName" -> name; case "getUniqueId" -> id; case "getName" -> name; case "getServer" -> Bukkit.getServer();
                case "getWorld" -> location.getWorld(); case "getLocation" -> location.clone();
                case "getInventory" -> inventory; case "getScoreboard" -> scoreboard;
                case "getGameMode" -> mode; case "setGameMode" -> { mode=(GameMode)args[0]; yield null; }
                case "getHealth", "getMaxHealth" -> 20.0;
                case "getFoodLevel" -> food; case "setFoodLevel" -> { food=(int)args[0]; yield null; }
                case "getSaturation" -> saturation; case "setSaturation" -> { saturation=(float)args[0]; yield null; }
                case "getFallDistance" -> fallDistance; case "setFallDistance" -> { fallDistance=(float)args[0]; yield null; }
                case "sendMessage" -> {
                    if(args!=null) for(Object value:args) messages.add(value instanceof net.kyori.adventure.text.Component c
                            ? net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().serialize(c) : String.valueOf(value));
                    yield null;
                }
                case "isOnline" -> online; case "getAllowFlight" -> allowFlight; case "isFlying" -> flying;
                case "setAllowFlight" -> { allowFlight=(boolean)args[0]; yield null; }
                case "setFlying" -> { flying=(boolean)args[0]; yield null; }
                case "getActivePotionEffects" -> new ArrayList<>(effects.values());
                case "addPotionEffect" -> { PotionEffect effect=(PotionEffect)args[0]; effects.put(effect.getType(),effect); yield true; }
                case "removePotionEffect" -> { effects.remove(args[0]); yield null; }
                case "teleport" -> {
                    Location target=(Location)args[0]; if(target.equals(rejectTarget)) yield false;
                    fireTeleportHook(target);
                    location=(target.equals(redirectSource) ? redirectDestination : target).clone(); yield true;
                }
                case "setVelocity" -> { velocity=((Vector)args[0]).clone(); yield null; }
                case "getVelocity" -> velocity.clone();
                case "openInventory" -> { opened=(Inventory)args[0]; yield null; }
                default -> defaultValue(method.getReturnType());
            });
        }
        void fireTeleportHook(Location target) {
            var hook=teleportHook; teleportHook=null;
            if(hook!=null) hook.accept(new PlayerTeleportEvent(player,location.clone(),target.clone()));
        }
    }
    static Object field(Object target,String name) throws Exception {
        for(Class<?> type=target.getClass();type!=null;type=type.getSuperclass()) {
            try { Field field=type.getDeclaredField(name); field.setAccessible(true); return field.get(target); }
            catch(NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }
    static Object invoke(Object target,Method method,Object[] args) {
        try { return method.invoke(target,args); } catch(ReflectiveOperationException failure) { throw new RuntimeException(failure); }
    }
    @SuppressWarnings("unchecked") static <T> T proxy(Class<T> type,BiFunction<Method,Object[],Object> handler) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(),new Class[]{type},(self,method,args)-> {
            if(method.getDeclaringClass()==Object.class) return switch(method.getName()) {
                case "equals" -> self==args[0]; case "hashCode" -> System.identityHashCode(self); default -> type.getSimpleName()+"Proxy";
            };
            return handler.apply(method,args);
        });
    }
    static Object defaultValue(Class<?> type) {
        if(!type.isPrimitive() || type==void.class) return null;
        if(type==boolean.class) return false; if(type==float.class) return 0f; if(type==double.class) return 0d;
        if(type==long.class) return 0L; if(type==short.class) return (short)0; if(type==byte.class) return (byte)0;
        if(type==char.class) return '\0'; return 0;
    }
}
