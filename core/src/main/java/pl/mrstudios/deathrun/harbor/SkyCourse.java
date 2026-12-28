package pl.mrstudios.deathrun.harbor;

import org.bukkit.*;
import java.util.*;
import pl.mrstudios.deathrun.arena.checkpoint.Checkpoint;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;
import static pl.mrstudios.deathrun.harbor.KiteRoute.Y;
import static pl.mrstudios.deathrun.harbor.SkyPath.*;

public final class SkyCourse {
    private SkyCourse() {}
    public static SkyPath of(World w) {
        if (w==null)return null;
        var key=w.getKey();
        if (!key.getNamespace().equals("sjrun"))return null;
        for(var c:SkyPath.values()) if(key.getKey().equals(c.slug))return c;
        return null;
    }
    public static boolean owns(World w){return of(w)!=null;}
    public static Location control(Location button) {
        World w=button.getWorld();var c=of(w);
        if(c==null)return null;
        var b=c.at(button.getBlockX(),button.getBlockY()-Y,button.getBlockZ());
        if(b==null)return null;
        var leg=b.leg();
        return new Location(w,b.bx()+.5+1.74*b.sign()*leg.dz(),Y+b.by(),b.bz()+.5-1.74*b.sign()*leg.dx(),leg.yaw()+90*b.sign(),34);
    }
    public static Location gallery(World w){
        SkyPath c=Objects.requireNonNull(of(w));
        var l=c.path.getLast();
        return new Location(w,l.X(0,LEN)+.5,Y+l.Y(LEN)+4.5,l.Z(0,LEN)+.5,l.yaw()+180,12);
    }
    static MapConfiguration.MapDefinition definition(World w,SkyPath c){
        var m=new MapConfiguration.MapDefinition();
        m.id=c.id;m.name=c.title;m.creator="三界工坊";m.world=w.getName();
        m.arenaSetupEnabled=false;m.arenaMaxPlayers=8;m.arenaRequiredPlayersToStart=2;
        m.arenaWaitingLobbyLocation=KiteCourse.viewingDeck(w);
        m.arenaCustomRunnerSpawns=true;m.arenaCustomDeathSpawns=true;
        for(int z:new int[]{2,0})for(int x:new int[]{-2,0,2})
            m.arenaRunnerSpawnLocations.add(new Location(w,x+.5,Y+1,z+.5,0,-2));
        for(var l:c.path) {
            int id=l.k()+1,h=Y+l.Y(GATE);
            var bounds=List.of(new Location(w,l.X(-6,GATE),h+1,l.Z(-6,GATE)),
                    new Location(w,l.X(6,GATE),h+7,l.Z(6,GATE)));
            var safe=new Location(w,l.X(0,GATE+2)+.5,h+1,l.Z(0,GATE+2)+.5,l.yaw(),4);
            m.arenaCheckpoints.add(new Checkpoint(id,safe,bounds,c.names.get(l.k())));
            m.arenaCustomCheckpointSpawns.add(id);
            m.arenaCheckpointPoints.add(KiteRoute.SCORE[l.k()]);
        }
        m.arenaFinishCheckpointId=m.arenaCheckpoints.size();
        for(int x=-5;x<=5;x++)for(int h=1;h<=6;h++) {
            m.arenaStartBarrierBlocks.add(new Location(w,x,Y+h,KiteRoute.START));
            m.arenaStartBarrierRestoreMaterials.add(Material.BARRIER);
        }
        for(var b:c.devices) {
            var t=KiteCourse.trap(b.effect());
            var key=new Location(w,b.bx(),Y+b.by(),b.bz());
            t.setButton(key);
            if(b.n()<2)m.arenaDeathSpawnLocations.add(control(key));
            var cells=new ArrayList<Location>();
            for(int u=-4;u<=4;u++)for(int d=b.d();d<=b.d()+3;d++)for(int h=b.bottom();h<=b.high();h++)
                cells.add(new Location(w,b.leg().X(u,d),Y+b.base()+h,b.leg().Z(u,d)));
            t.setLocations(t.filter(cells));
            m.arenaTraps.add(t);
        }
        return m;
    }
}
