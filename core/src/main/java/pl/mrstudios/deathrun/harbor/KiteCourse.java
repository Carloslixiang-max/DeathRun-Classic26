package pl.mrstudios.deathrun.harbor;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;

import java.util.*;
import pl.mrstudios.deathrun.api.arena.trap.ITrap;
import pl.mrstudios.deathrun.arena.checkpoint.Checkpoint;
import pl.mrstudios.deathrun.arena.trap.impl.*;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

/** Runtime map only. No backup, import or conversion of existing race maps. */
public final class KiteCourse {
    private KiteCourse() {}
    public static boolean harbor(World w) { return w!=null && w.getKey().equals(KiteWorld.KEY); }
    public static Location viewingDeck(World world) { return new Location(world,.5,Y+5,-26.5,0,-8); }
    /** Give each arrival a clear line of sight towards the start. */
    public static Location openSpot(World world, org.bukkit.entity.Player joining) {
        var people = world.getPlayers();
        Location result = viewingDeck(world);
        int fewest = Integer.MAX_VALUE;
        for (int shift : new int[]{0,-2,2,-4,4,-6,6,8}) {
            Location seat = viewingDeck(world).add(shift,0,0);
            seat.setYaw((float)Math.toDegrees(Math.atan2(shift,31.5)));
            int count = 0;
            for (var player : people) {
                if (player == joining) continue;
                if (player.getLocation().distanceSquared(seat) < 2.25) count++;
            }
            if (count == 0) return seat;
            if (count < fewest) { fewest = count; result = seat; }
        }
        return result;
    }

    public static Location control(Location button) {
        return new Location(button.getWorld(),DEATH_X+2.24,Y+DEATH_DECK+1,
                button.getBlockZ()+.5,90,26.5f);
    }
    public static Location gallery(World world) { return new Location(world,0.5,Y+3.5,END+5.5,180,6); }
    static MapConfiguration.MapDefinition definition(World w,KiteRoute course) {
        var m=new MapConfiguration.MapDefinition();
        m.id=Friends.COURSE; m.name="纸鸢港";m.creator="三界工坊";
        m.world=w.getName();m.arenaSetupEnabled=false;
        m.arenaWaitingLobbyLocation=viewingDeck(w);
        for(int z:new int[]{2,0})for(int x:new int[]{-2,0,2})
            m.arenaRunnerSpawnLocations.add(new Location(w,x+.5,Y+1,z+.5,0,-2));
        m.arenaCustomRunnerSpawns=true;m.arenaCustomDeathSpawns=true;
        for(int i=0;i<GATES.length;i++) {
            int z=gate(i);
            m.arenaCheckpoints.add(new Checkpoint(i+1,new Location(w,.5,Y+1,z+1.5,0,-1),
                    List.of(new Location(w,-6,Y+1,z),new Location(w,6,Y+6,z)),GATES[i]));
            m.arenaCustomCheckpointSpawns.add(i+1);
            m.arenaCheckpointPoints.add(SCORE[i]);
        }
        m.arenaFinishCheckpointId=GATES.length;
        m.arenaMaxPlayers=8;m.arenaRequiredPlayersToStart=2;
        for(int x=-5;x<=5;x++)for(int h=1;h<=6;h++) {
            m.arenaStartBarrierBlocks.add(new Location(w,x,Y+h,START));
            m.arenaStartBarrierRestoreMaterials.add(Material.BARRIER);
        }
        for(Station s:course.stations()) {
            ITrap trap=trap(s.effect());
            var button=new Location(w,DEATH_X,Y+DEATH_DECK+1,s.buttonZ());
            if(s.n()<=2)m.arenaDeathSpawnLocations.add(control(button));
            var span=new ArrayList<Location>();
            for(int z=s.start();z<=s.end();z++) for(int x=s.left();x<=s.right();x++)
                for(int h=s.low();h<=s.high();h++)span.add(new Location(w,x,Y+h,z));
            trap.setButton(button);
            trap.setLocations(trap.filter(span));
            m.arenaTraps.add(trap);
        }
        return m;
    }
    static ITrap trap(KiteRoute.Effect effect){
        return switch(effect){
            case GAP -> new TrapDisappearingParkour();
            case PUSH -> new TrapKnockBack();
            case EMBER -> new TrapFireFloor();
            case RISE -> new TrapLaunchPlayers();
            case CRYSTAL -> new TrapGlassFloor();
            case SURGE -> new TrapFlood();
            case TRAIL -> new TrapFireTrail();
            case SPARKS -> {
                var spark=new TrapParticles();
                spark.setExtra(Particle.CHERRY_LEAVES,2,.18);
                yield spark;
            }
            case GUARDIAN -> new TrapGiant();
            case SAND -> new TrapQuicksand();
            case MINES -> new TrapMinefield();
            case DROP -> new TrapDisappearingBlocks();
        };
    }
}
