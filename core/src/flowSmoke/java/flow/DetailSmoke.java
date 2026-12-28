package flow;

import org.bukkit.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.block.BlockFace;
import org.bukkit.util.Vector;
import pl.mrstudios.deathrun.arena.listener.ArenaTeleportPadListener;
import pl.mrstudios.deathrun.arena.pad.TeleportPad;
import pl.mrstudios.deathrun.command.CommandDeathRun;
import java.nio.file.Files;
import java.util.*;

/** CI-only: real setup commands, rejected writes and actual pad blocks on Paper. */
final class DetailSmoke {
    static void setup(FlowSmokePlugin.Simulation s) throws Exception {
        var map=s.map;
        var editor=s.actor();
        var originalCheckpoints=new ArrayList<>(map.arenaCheckpoints);
        var originalCustom=new ArrayList<>(map.arenaCustomCheckpointSpawns);
        var originalStart=map.arenaRunnerStartLocation;
        var path=s.configuration.map().getBindFile();
        var target=map.arenaRunnerSpawnLocations.getFirst().clone(); target.setYaw(37f); target.setPitch(9f);
        var commands=new CommandDeathRun(s.plugin, null, null, s.manager, null, null, s.trace, null, s.configuration);
        @SuppressWarnings("unchecked") var edit=(Set<UUID>)FlowSmokePlugin.field(commands,"setupEditModePlayers");
        @SuppressWarnings("unchecked") var selected=(Map<UUID,String>)FlowSmokePlugin.field(commands,"setupMapSelection");
        edit.add(editor.id); selected.put(editor.id,map.id);
        try {
            editor.location=target.clone();
            commands.setupCheckpointMove(editor.player,1);
            s.check(map.arenaCheckpoints.getFirst().spawn().equals(target),"legacy cp move preserves exact location and orientation");
            s.check(map.arenaCustomCheckpointSpawns.contains(1),"legacy cp move marks custom respawn");
            s.check(Files.exists(path),"checkpoint command writes real map YAML");
            byte[] before=Files.readAllBytes(path);
            map.arenaCustomCheckpointSpawns.remove(Integer.valueOf(1));
            editor.location.add(.125,0,0);
            s.configuration.map().withBindFile(s.data.resolve("missing-parent/map.yml"));
            commands.setCheckpointSpawn(editor.player,1);
            s.check(map.arenaCheckpoints.getFirst().spawn().equals(target),"failed save rolls back checkpoint position");
            s.check(!map.arenaCustomCheckpointSpawns.contains(1),"failed save rolls back custom marker");
            s.check(Arrays.equals(before,Files.readAllBytes(path)),"failed save leaves previous YAML intact");
            s.check(editor.messages.stream().anyMatch(text->text.contains("位置保存失败")),"failed save gives actionable feedback");
            s.configuration.map().withBindFile(path);
            var feet=target.getBlock(); var saved=feet.getBlockData().clone();
            try {
                for(Material hazard:List.of(Material.WATER,Material.LAVA,Material.POWDER_SNOW,Material.FIRE)) {
                    feet.setType(hazard,false); editor.location=target.clone().add(.125,0,0);
                    s.check(!pl.mrstudios.deathrun.classic.runner.SpawnSafety.isSafe(target),"reject unsafe spawn "+hazard);
                    commands.setRunnerMainStart(editor.player,map.id);
                    commands.setCheckpointSpawn(editor.player,1);
                    s.check(Objects.equals(originalStart,map.arenaRunnerStartLocation)
                            && map.arenaCheckpoints.getFirst().spawn().equals(target),"unsafe setup leaves saved positions unchanged "+hazard);
                }
            } finally { feet.setBlockData(saved,false); }
            editor.location=target.clone();
            int messages=editor.messages.size(); commands.setRunnerMainStart(editor.player,"missing-map");
            s.check(editor.messages.size()>messages,"missing runnerstart map reports error instead of silence");
        } finally {
            s.configuration.map().withBindFile(path);
            map.arenaCheckpoints=originalCheckpoints; map.arenaCustomCheckpointSpawns=originalCustom;
            map.arenaRunnerStartLocation=originalStart; editor.location=editor.original.clone();
        }
    }

    static void pad(FlowSmokePlugin.Simulation s,FlowSmokePlugin.Actor actor,boolean allowed,String phase) {
        var original=s.map.teleportPads;
        var oldLocation=actor.location.clone(); var oldVelocity=actor.velocity.clone(); float oldFall=actor.fallDistance;
        var source=s.map.arenaWaitingLobbyLocation.clone().subtract(0,1,0).getBlock();
        var block=source.getBlockData().clone();
        var target=s.map.arenaRunnerSpawnLocations.getFirst().clone();
        try {
            source.setType(Material.STONE_PRESSURE_PLATE,false);
            s.map.teleportPads=new ArrayList<>(List.of(new TeleportPad(source.getLocation(),target)));
            actor.velocity=new Vector(.8,-2,.6); actor.fallDistance=8;
            var event=new PlayerInteractEvent(actor.player,Action.PHYSICAL,null,source,BlockFace.UP);
            event.setCancelled(true); // The arena intentionally suppresses vanilla redstone.
            new ArenaTeleportPadListener(s.manager).onPlayerEnterPlate(event);
            if(allowed) s.check(actor.location.equals(target) && actor.velocity.lengthSquared()==0
                    && actor.fallDistance==0,"active custom pad teleports without stale motion: "+phase);
            else s.check(actor.location.equals(oldLocation) && actor.velocity.lengthSquared()>0
                    && actor.fallDistance==8,"pad blocked without side effects: "+phase);
        } finally {
            source.setBlockData(block,false); s.map.teleportPads=original;
            actor.location=oldLocation; actor.velocity=oldVelocity; actor.fallDistance=oldFall;
        }
    }
}
