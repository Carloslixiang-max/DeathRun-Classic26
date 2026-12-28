package pl.mrstudios.deathrun.classic.tobee;

import java.util.List;
import java.util.HashSet;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static pl.mrstudios.deathrun.classic.tobee.ToBeeCandidateProfileService.*;

class MeadowControlsTest {
    @Test void everyPlatformHasItsCorrectSignWithinReach() {
        var seen=new HashSet<BlockPos>();
        for(var v:ToBeeSpawnGeometry.CONTROLS) {
            var b=v.button();
            var from=v.landing();
            var key=new BlockPos(b.x(),b.y(),b.z());
            var sign=MeadowControls.plaque(key);
            assertNotNull(sign);
            assertTrue(seen.add(sign));
            assertEquals(key,MeadowControls.control(sign));
            double eyeToSign=Math.pow(from.x()-sign.x(),2)+Math.pow(from.y()+1.62-(sign.y()+.5),2)
                    +Math.pow(from.z()-sign.z(),2);
            assertTrue(eyeToSign<=3.4*3.4,v.id());
        }
        assertEquals(23,seen.size());
        assertNull(MeadowControls.control(new BlockPos(0,0,0)));
        assertNull(MeadowControls.control(new BlockPos(26,35,51)));
    }
    @Test void redTilesUseTheLowerGallery() {
        var key=new ToBeeSpawnGeometry.Pos(15,35,60);
        var pad=ToBeeSpawnGeometry.CONTROLS.stream().filter(c->key.equals(c.button())).findFirst().orElseThrow();
        assertEquals(new ToBeeSpawnGeometry.Pos(32,23,74),pad.landing());
    }
    @Test void applyStageScoresOnlyToTheAllZeroFriendPreset() {
        var zeros=java.util.Collections.nCopies(6,0);
        var changed=List.of(0,0,0,0,0,20);
        for (int i=0;i<6;i++) {
            assertEquals(List.of(3,5,7,9,11,16).get(i).intValue(),MeadowControls.points(MAP_ID,true,zeros,i));
            assertEquals(0,MeadowControls.points(MAP_ID,false,zeros,i));
            assertEquals(0,MeadowControls.points("other",true,zeros,i));
            assertEquals(changed.get(i).intValue(),MeadowControls.points(MAP_ID,true,changed,i));
        }
        assertEquals(0,MeadowControls.points(MAP_ID,true,List.of(0,0,0),2));
        assertEquals(0,MeadowControls.points(MAP_ID,true,zeros,6));
        assertEquals(0,MeadowControls.points(MAP_ID,true,zeros,-1));
    }
}
