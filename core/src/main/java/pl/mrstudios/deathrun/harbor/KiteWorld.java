package pl.mrstudios.deathrun.harbor;

import io.papermc.paper.math.Position;
import org.bukkit.*;
import org.bukkit.scheduler.BukkitRunnable;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.classic.runner.SpawnSafety;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

public final class KiteWorld {
    public static final NamespacedKey KEY=new NamespacedKey("sjrun","kite_port_v1");
    public static NamespacedKey keyOf(String id) {
        if (Friends.COURSE.equals(id))return KEY;
        var track=SkyPath.byId(id);
        return track==null ? null : new NamespacedKey("sjrun", track.slug);
    }
    static final String FORMAT="SJ-KITE-PORT-1";
    private final pl.mrstudios.deathrun.plugin.Entrypoint plugin;
    private final ArenaManager rooms;
    private long began;
    private long compute, load;
    public KiteWorld(pl.mrstudios.deathrun.plugin.Entrypoint plugin, ArenaManager rooms) { this.plugin=plugin; this.rooms=rooms; }

    public void prepare() {
        if(!rooms.friends().harbor())return;
        if(rooms.runtimeByMapId(Friends.COURSE)!=null || plugin.getConfiguration().map().getMapById(Friends.COURSE)!=null) {
            plugin.getLogger().warning("已存在同名旧赛道，跳过纸鸢港");
            return;
        }
        // Paper creates a world synchronously. On normal POSTWORLD startup finish that
        // step before logins, instead of stalling a later live server tick. Do not
        // do it in front of players if enabled late. Chunk generation stays async.
        if (Bukkit.getOnlinePlayers().isEmpty()) {
            prepareEmpty();
            return;
        }
        plugin.getLogger().info("纸鸢港等候空服时初始化，原有玩法保持开放。");
        new BukkitRunnable() {
            @Override public void run() {
                if (!Bukkit.getOnlinePlayers().isEmpty()) return;
                cancel();
                prepareEmpty();
            }
        }.runTaskTimer(plugin,100L,100L);
    }
    private void prepareEmpty() {
        began=System.nanoTime();
        try {
            var plan=new KitePlan();
            compute=millis(began);
            open(plan);
        } catch (RuntimeException bad) { fail(bad); }
    }
    private static long millis(long t) {return (System.nanoTime()-t)/1_000_000L;}
    private void fail(Exception why) {
        plugin.getLogger().log(Level.WARNING,"纸鸢港未开放，保留世界和旧配置。"+why.getMessage(),why);
    }
    static Path dimensions(Path level){
        Path path=level.toAbsolutePath().normalize();
        return path.endsWith("dimensions/minecraft/overworld")?path.getParent().getParent():path.resolve("dimensions");
    }
    static void requireFolder(Path path) throws IOException {
        if (!Files.isDirectory(path,NOFOLLOW_LINKS)||!path.toRealPath().equals(path))
            throw new IOException("目录归属检查未通过");
    }
    private static String read(Path path) throws IOException {
        if(!Files.isRegularFile(path,NOFOLLOW_LINKS)||Files.size(path)>192)
            throw new IOException("归属记录缺失");
        return Files.readString(path);
    }
    static void record(Path path,String content)throws IOException {
        Files.writeString(path,content,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE,StandardOpenOption.DSYNC);
    }
    static UUID verify(Path level,Path folder,Path manifest,UUID main)throws IOException {
        return verify(level,folder,manifest,main,FORMAT);
    }
    static UUID verify(Path level,Path folder,Path manifest,UUID main,String format)throws IOException {
        requireFolder(level);
        if(!Files.notExists(folder.getParent(),NOFOLLOW_LINKS))requireFolder(folder.getParent());
        boolean fresh=Files.notExists(folder,NOFOLLOW_LINKS);
        if(fresh && Files.notExists(manifest,NOFOLLOW_LINKS))return null;
        if(fresh)throw new IOException("已登记的赛道目录缺失");
        requireFolder(folder);
        String mark=read(folder.resolve(".sjrun-owner"));
        if(!read(manifest).equals(mark))throw new IOException("赛道与登记文件不匹配");
        String[] fields=mark.split("\n",-1);
        if(fields.length!=4 || !fields[0].equals(format) || !fields[1].equals(main.toString()) || !fields[3].isEmpty())
            throw new IOException("赛道不属于当前服务器");
        try(var paths=Files.walk(folder)){
            if(paths.anyMatch(Files::isSymbolicLink))throw new IOException("赛道目录内有符号链接");
        }
        return UUID.fromString(fields[2]);
    }
    private void open(KitePlan plan) {
        long stamp=System.nanoTime();
        try {
            if(Bukkit.getWorld(KEY)!=null)throw new IOException("赛道已由其他服务加载");
            World main=Objects.requireNonNull(Bukkit.getWorld(NamespacedKey.minecraft("overworld")));
            Path root=dimensions(main.getWorldPath());
            var folder=root.resolve(KEY.getNamespace()).resolve(KEY.getKey());
            var home=plugin.getDataFolder().toPath().toAbsolutePath().normalize();
            requireFolder(home);
            var manifest=home.resolve("kite-port.v1.owner");
            UUID owner=verify(root,folder,manifest,main.getUID());
            var gen=new KiteGenerator(plan);
            var builder=WorldCreator.ofKey(KEY).environment(World.Environment.NORMAL).generateStructures(false)
                    .seed(1260429L).generator(gen).forcedSpawnPosition(Position.block(0,Y+5,-27),0,-8);
            var w=Objects.requireNonNull(builder.createWorld(),"未载入赛道");
            if (!w.getKey().equals(KEY) || !w.getWorldPath().toAbsolutePath().normalize().equals(folder)
                    || w.getGenerator()!=gen || (owner!=null && !w.getUID().equals(owner)))
                throw new IOException("赛道路径、生成器或标识不匹配");
            requireFolder(folder);
            if(owner==null) {
                String mark=FORMAT+"\n"+main.getUID()+"\n"+w.getUID()+"\n";
                record(folder.resolve(".sjrun-owner"),mark);
                record(manifest,mark);
            }
            settings(w);
            load=millis(stamp);
            new Warm(w,plan).runTaskTimer(plugin,1L,1L);
        } catch(Exception failure){fail(failure);}
    }
    static void settings(World w) {
        w.setViewDistance(Math.min(8,Bukkit.getViewDistance()));
        w.setSimulationDistance(Math.min(4,Bukkit.getSimulationDistance()));
        w.setGameRule(GameRules.KEEP_INVENTORY,true);
        w.setGameRule(GameRules.PVP,false);
        w.setGameRule(GameRules.ADVANCE_TIME,false);w.setGameRule(GameRules.ADVANCE_WEATHER,false);
        w.setGameRule(GameRules.SPAWN_MOBS,false);w.setGameRule(GameRules.SPAWN_MONSTERS,false);
        w.setGameRule(GameRules.SPAWN_PHANTOMS,false);w.setGameRule(GameRules.SPAWN_PATROLS,false);
        w.setGameRule(GameRules.RESPAWN_RADIUS,0);w.setGameRule(GameRules.SHOW_ADVANCEMENT_MESSAGES,false);
        w.setGameRule(GameRules.SHOW_DEATH_MESSAGES,false);
        w.setGameRule(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER,0);w.setGameRule(GameRules.RANDOM_TICK_SPEED,0);
        w.setDifficulty(Difficulty.PEACEFUL);w.setTime(1450);w.setStorm(false);w.setThundering(false);
        w.getWorldBorder().setCenter(.5,110.5);w.getWorldBorder().setSize(368);
    }

    private final class Warm extends BukkitRunnable {
        private final World w;
        private final KitePlan plan;
        private final List<CompletableFuture<Chunk>> pending=new ArrayList<>();
        private int next;
        private static final int TOTAL=36;
        private final CoursePreload progress=new CoursePreload(TOTAL,java.time.Duration.ofMinutes(3));
        Warm(World w,KitePlan plan){this.w=w;this.plan=plan;}
        @Override public void run(){
            try {
                if(!plugin.isEnabled() || Bukkit.getWorld(KEY)!=w)
                    throw new IOException("纸鸢港预载时插件已停用或世界已变化");
                for(var it=pending.iterator();it.hasNext();){
                    var job=it.next();
                    if(!job.isDone())continue;
                    var chunk=Objects.requireNonNull(job.join());
                    if(chunk.getWorld()!=w)throw new IOException("预载到了错误的世界");
                    chunk.addPluginChunkTicket(plugin);
                    it.remove();
                }
                progress.tick(System.nanoTime(),next-pending.size());
                while(next<TOTAL && pending.size()<4) {
                    int i=next++;
                    pending.add(w.getChunkAtAsync((i&1)-1,(i>>1)-2,true));
                }
                if(next==TOTAL && pending.isEmpty()) {
                    finish(w,plan);
                    cancel();
                }
            } catch(Exception error) {
                w.removePluginChunkTickets(plugin);
                cancel();fail(error);
            }
        }
    }
    private void finish(World w,KitePlan plan)throws IOException {
        long t=System.nanoTime();
        if(!w.getPlayers().isEmpty())throw new IOException("初始化前赛道已有玩家");
        MapConfiguration.MapDefinition map=KiteCourse.definition(w,plan.track);
        if(!SpawnSafety.isSafe(map.arenaWaitingLobbyLocation)
                || map.arenaRunnerSpawnLocations.stream().anyMatch(p -> !SpawnSafety.isSafe(p))
                || map.arenaDeathSpawnLocations.stream().anyMatch(p -> !SpawnSafety.isSafe(p))
                || map.arenaCheckpoints.stream().anyMatch(c -> !SpawnSafety.isSafe(c.spawn())))
            throw new IOException("赛道落脚点不安全");
        // A crash during a floor swap can leave air or magma in a saved chunk. Reconstruct
        // only the 12 transient trigger volumes, never any adjacent structure or legacy map.
        for(Station s:plan.track.stations()) {
            for(int x=s.left();x<=s.right();x++)for(int z=s.start();z<=s.end();z++)for(int h=s.low();h<=s.high();h++) {
                var block=w.getBlockAt(x,Y+h,z);
                String wanted="minecraft:"+plan.at(x,h,z);
                if(!block.getBlockData().getAsString().equals(wanted))
                    block.setBlockData(Bukkit.createBlockData(wanted),false);
            }
        }
        rooms.registerCourse(map);
        KiteGuard guard=new KiteGuard(rooms,w,plugin);
        plugin.getServer().getPluginManager().registerEvents(guard,plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin,guard,2L,2L);
        plugin.getLogger().info("纸鸢港就绪 · 6 道门 / 12 机关 · computeMs="+compute+" worldMs="+load
                +" bindMs="+millis(t)+" totalMs="+millis(began));
        KiteAdmission admission=new KiteAdmission(plugin,w,rooms);
        rooms.setKiteAdmission(admission);
        Bukkit.getPluginManager().registerEvents(admission,plugin);
        Bukkit.getScheduler().runTaskTimer(plugin,admission,1L,1L);
    }
}
