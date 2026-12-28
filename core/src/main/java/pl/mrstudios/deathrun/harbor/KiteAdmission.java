package pl.mrstudios.deathrun.harbor;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.plugin.Plugin;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.arena.ArenaManager.JoinResult;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * Load the narrow playing strip without blocking a game tick on region files.
 * Before it is ready we own only an arrival request, never the player or inventory.
 * All queue, ticket and admission operations are on the server thread.
 */
public final class KiteAdmission implements Runnable,Listener {
    private record Request(Player player, Location from, GameMode mode, long deadline) {
        boolean valid() {
            if (!player.isOnline() || player.isDead() || player.isInsideVehicle()
                    || player.getWorld()!=from.getWorld() || player.getGameMode()!=mode
                    || player.getServer().getPlayer(player.getUniqueId())!=player) return false;
            return from.distanceSquared(player.getLocation()) <= 36.0 && System.nanoTime()-deadline < 0;
        }
    }

    private final World world;
    private final String course;
    private final String display;
    private final List<SkyPath.Grid> pinned;
    public String id(){ return course; }
    private final ArenaManager rooms;
    private final Plugin owner;
    private final Map<UUID,Request> queued=new LinkedHashMap<>();
    private final List<CompletableFuture<Chunk>> loads=new ArrayList<>();
    private int expiry=900;
    private int index;
    private boolean warm=true;

    KiteAdmission(Plugin owner,World world,ArenaManager rooms){
        this(owner,world,rooms,Friends.COURSE,"纸鸢港",java.util.stream.IntStream.range(0,36)
                .mapToObj(i->new SkyPath.Grid((i&1)-1,(i>>1)-2)).toList());
    }
    KiteAdmission(Plugin owner,World world,ArenaManager rooms,String id,String name,List<SkyPath.Grid> chunks){
        this.course=id;
        this.display=name;
        this.pinned=List.copyOf(chunks);
        this.owner=owner;
        this.world=world;
        this.rooms=rooms;
    }

    public int reservations(){ return queued.size(); }
    public boolean requested(Player p){ return queued.containsKey(p.getUniqueId()); }
    public boolean ready(){ return warm && Bukkit.getWorld(world.getKey())==world; }
    public boolean cancel(Player p){ return queued.remove(p.getUniqueId())!=null; }
    public void stop(){
        for (var entry:List.copyOf(queued.values())) cancelWithNotice(entry.player);
        queued.clear();
        if(!warm) release();
    }

    private void cancelWithNotice(Player p) {
        if (cancel(p) && p.isOnline()) p.sendMessage(Component.text("已取消"+display+"入场，物品保持原样。",YELLOW));
    }
    public JoinResult request(Player p,int capacity) {
        if (requested(p))return JoinResult.ALREADY_IN_MAP;
        if (capacity<=queued.size())return JoinResult.MAP_FULL;
        if (Bukkit.getWorld(world.getKey())!=world || warm) return JoinResult.MAP_UNAVAILABLE;
        if (rooms.isQueuedSnapshot(p) || rooms.hasPendingSnapshot(p) || !p.isOnline()
                || p.isDead() || p.isInsideVehicle())return JoinResult.PLAYER_STATE_SAVE_FAILED;
        queued.put(p.getUniqueId(),new Request(p,p.getLocation(),p.getGameMode(),System.nanoTime()+20_000_000_000L));
        return JoinResult.PREPARING;
    }
    private void release() {
        loads.clear();index=0;warm=false;
        if (Bukkit.getWorld(world.getKey())==world) world.removePluginChunkTickets(owner);
    }

    @Override public void run() {
        if (warm && queued.isEmpty()) {
            if (rooms.playersInMap(course)>0) expiry=600;
            else if (--expiry<=0) release();
            return;
        }
        if (!warm && queued.isEmpty()) {
            if (index!=0) release();
            return;
        }
        try {
            if (Bukkit.getWorld(world.getKey())!=world) throw new IllegalStateException("实例已更换");
            for (var pending:List.copyOf(queued.values())) {
                if (!pending.valid()) cancelWithNotice(pending.player);
            }
            if (queued.isEmpty()) return;
            if (!warm) {
                for (var it=loads.iterator();it.hasNext();) {
                    var job=it.next();
                    if (!job.isDone())continue;
                    Chunk chunk=Objects.requireNonNull(job.join());
                    if (chunk.getWorld()!=world) throw new IllegalStateException("区块归属不符");
                    chunk.addPluginChunkTicket(owner);
                    it.remove();
                }
                while(index<pinned.size() && loads.size()<6) {
                    var c=pinned.get(index++);
                    loads.add(world.getChunkAtAsync(c.x(),c.z(),true));
                }
                if(index<pinned.size() || !loads.isEmpty())return;
                warm=true;
                expiry=600;
            }
            // One journal and one real teleport at most per tick when several friends arrive together.
            var next=queued.values().iterator().next();
            Player p=next.player;
            if (!cancel(p)) return;
            JoinResult result=rooms.joinMap(p,course);
            if(result==JoinResult.JOINED)p.sendMessage(Component.text("已抵达"+display+"。",GREEN));
            else p.sendMessage(Component.text("本次未能加入"+display+"，请查看等待区状态。",YELLOW));
        } catch (RuntimeException failure) {
            owner.getLogger().warning(display+"预载未完成，取消本次排队。"+failure.getMessage());
            stop();
        }
    }

    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void warp(PlayerTeleportEvent e){ cancelWithNotice(e.getPlayer()); }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void damage(EntityDamageEvent e){
        if (e.getEntity() instanceof Player p && e.getFinalDamage()>0) cancelWithNotice(p);
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void mode(PlayerGameModeChangeEvent e){ cancelWithNotice(e.getPlayer()); }
    @EventHandler public void died(PlayerDeathEvent e){cancel(e.getEntity());}
    @EventHandler public void disconnect(PlayerQuitEvent e){cancel(e.getPlayer());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true)
    public void command(PlayerCommandPreprocessEvent e) {
        if (!requested(e.getPlayer()))return;
        // Leave is handled by the normal command path. Never block unrelated commands
        // in a player's previous world while our queue has no snapshot.
        if (!pl.mrstudios.deathrun.player.RecoveryCommands.participant(e.getMessage()))
            cancelWithNotice(e.getPlayer());
    }
}
