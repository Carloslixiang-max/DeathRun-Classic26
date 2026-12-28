package pl.mrstudios.deathrun.harbor;

import io.papermc.paper.math.Position;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.bukkit.*;
import org.bukkit.scheduler.BukkitRunnable;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.classic.runner.SpawnSafety;
import pl.mrstudios.deathrun.plugin.Entrypoint;

import static pl.mrstudios.deathrun.harbor.KiteRoute.Y;
import static pl.mrstudios.deathrun.harbor.KiteWorld.*;

/** One root-bound, opt-in world per blueprint. No edits to legacy course files or worlds. */
public final class SkyWorld {
    private final Entrypoint plugin;
    private final ArenaManager rooms;
    private final SkyPath course;

    private SkyWorld(Entrypoint plugin,ArenaManager rooms,SkyPath course) {
        this.plugin=plugin;this.rooms=rooms;this.course=course;
    }
    public static void prepare(Entrypoint plugin,ArenaManager rooms){
        var enabled=Arrays.stream(SkyPath.values()).filter(c->rooms.friends().includes(c.id)).toList();
        if(enabled.isEmpty())return;
        Runnable open=()->enabled.forEach(c->new SkyWorld(plugin,rooms,c).open());
        if(Bukkit.getOnlinePlayers().isEmpty())open.run();
        else new BukkitRunnable(){
            @Override public void run(){
                if(!Bukkit.getOnlinePlayers().isEmpty())return;
                cancel();open.run();
            }
        }.runTaskTimer(plugin,100L,100L);
    }
    private void fail(Exception ex){
        plugin.getLogger().log(Level.WARNING,course.title+" 未开放，保留赛道目录和旧图。"+ex.getMessage(),ex);
    }
    private void open(){
        try {
            var key=Objects.requireNonNull(keyOf(course.id));
            if(rooms.runtimeByMapId(course.id)!=null || plugin.getConfiguration().map().getMapById(course.id)!=null
                    || Bukkit.getWorld(key)!=null)throw new IOException("已有同名地图或世界");
            World main=Objects.requireNonNull(Bukkit.getWorld(NamespacedKey.minecraft("overworld")));
            var root=dimensions(main.getWorldPath());
            var folder=root.resolve(key.getNamespace()).resolve(key.getKey());
            var home=plugin.getDataFolder().toPath().toAbsolutePath().normalize();
            requireFolder(home);
            var manifest=home.resolve(course.slug+".owner");
            var format="SJ-RACE-"+course.slug;
            UUID previous=verify(root,folder,manifest,main.getUID(),format);
            SkyScene scene=new SkyScene(course);
            SkyGenerator gen=new SkyGenerator(scene);
            World world=Objects.requireNonNull(WorldCreator.ofKey(key).environment(World.Environment.NORMAL)
                    .seed(112928L+course.ordinal()).generator(gen).generateStructures(false)
                    .forcedSpawnPosition(Position.block(0,Y+5,-27),0,-6).createWorld());
            if(!world.getKey().equals(key) || !world.getWorldPath().toAbsolutePath().normalize().equals(folder)
                    || world.getGenerator()!=gen || previous!=null && !previous.equals(world.getUID()))
                throw new IOException("路径、生成器或世界标识不一致");
            requireFolder(folder);
            if(previous==null){
                String mark=format+"\n"+main.getUID()+"\n"+world.getUID()+"\n";
                record(folder.resolve(".sjrun-owner"),mark);record(manifest,mark);
            }
            settings(world);
            world.getWorldBorder().setCenter(43.5,43.5);
            world.getWorldBorder().setSize(384);
            world.setTime(course==SkyPath.BELLS?11420L:1900L);
            new Warm(world,scene).runTaskTimer(plugin,2,1);
        }catch(Exception ex){ fail(ex); }
    }
    private final class Warm extends BukkitRunnable {
        final World world;
        final SkyScene plan;
        final List<SkyPath.Grid> chunks=course.warm();
        final List<CompletableFuture<Chunk>> jobs=new ArrayList<>();
        final CoursePreload progress=new CoursePreload(chunks.size(),java.time.Duration.ofMinutes(4));
        int next;
        Warm(World world,SkyScene scene){this.world=world;this.plan=scene;}
        @Override public void run(){
            try{
                if(!plugin.isEnabled() || Bukkit.getWorld(keyOf(course.id))!=world)
                    throw new IOException("空中赛道预载时插件已停用或世界已变化");
                for(var it=jobs.iterator();it.hasNext();){
                    var job=it.next();
                    if(!job.isDone())continue;
                    var chunk=Objects.requireNonNull(job.join());
                    if(chunk.getWorld()!=world)throw new IOException("赛道预载目标异常");
                    chunk.addPluginChunkTicket(plugin);it.remove();
                }
                progress.tick(System.nanoTime(),next-jobs.size());
                while(next<chunks.size() && jobs.size()<3){
                    var c=chunks.get(next++);
                    jobs.add(world.getChunkAtAsync(c.x(),c.z(),true));
                }
                if(next<chunks.size() || !jobs.isEmpty())return;
                bind();cancel();
            }catch(Exception ex){world.removePluginChunkTickets(plugin);cancel();fail(ex);}
        }
        void bind()throws IOException {
            if(!world.getPlayers().isEmpty())throw new IOException("赛道已有访客");
            for(var device:course.devices) {
                var leg=device.leg();
                for(int d=device.d();d<=device.d()+3;d++)for(int u=-4;u<=4;u++)
                    for(int dh=device.bottom();dh<=device.high();dh++){
                        int x=leg.X(u,d),z=leg.Z(u,d),h=device.base()+dh;
                        var block=world.getBlockAt(x,Y+h,z);
                        String wanted="minecraft:"+plan.at(x,h,z);
                        if(!block.getBlockData().getAsString().equals(wanted))block.setBlockData(Bukkit.createBlockData(wanted),false);
                    }
                if(world.getBlockAt(device.bx(),Y+device.by(),device.bz()).getType()!=Material.STONE_BUTTON)
                    throw new IOException("机关缺失 "+(device.n()+1));
            }
            var map=SkyCourse.definition(world,course);
            if(!SpawnSafety.isSafe(map.arenaWaitingLobbyLocation)
                    ||map.arenaRunnerSpawnLocations.stream().anyMatch(p->!SpawnSafety.isSafe(p))
                    ||map.arenaDeathSpawnLocations.stream().anyMatch(p->!SpawnSafety.isSafe(p))
                    ||map.arenaCheckpoints.stream().anyMatch(p->!SpawnSafety.isSafe(p.spawn()))
                    ||map.arenaTraps.stream().anyMatch(t->t.getLocations().isEmpty() ||
                        !SpawnSafety.isSafe(SkyCourse.control(t.getButton()))))
                throw new IOException("落脚点或机关未通过检查");
            rooms.registerCourse(map);
            var guard=new KiteGuard(rooms,world,plugin);
            Bukkit.getPluginManager().registerEvents(guard,plugin);
            Bukkit.getScheduler().runTaskTimer(plugin,guard,2,2);
            var loader=new KiteAdmission(plugin,world,rooms,course.id,course.title,chunks);
            rooms.setKiteAdmission(loader);
            Bukkit.getPluginManager().registerEvents(loader,plugin);
            Bukkit.getScheduler().runTaskTimer(plugin,loader,1,1);
            plugin.getLogger().info(course.title+"就绪 · 6 道门 / 12 机关 · "+chunks.size()+" 区块");
        }
    }
}
