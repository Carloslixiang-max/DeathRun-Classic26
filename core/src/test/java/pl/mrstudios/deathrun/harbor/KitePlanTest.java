package pl.mrstudios.deathrun.harbor;

import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static pl.mrstudios.deathrun.harbor.KiteRoute.*;

class KitePlanTest {
    static final KitePlan plan=new KitePlan();
    @Test void collisionFreeJumpLanesAndClearFallSpace() {
        for(int z=START+1;z<=END;z++)for(int x=MIN_X;x<=MAX_X;x++) {
            var p=plan.track.tile(x,z);
            if(p==null)continue;
            String token=plan.at(x,p.height(),z);
            assertNotEquals("air",token);
            for(int h=p.height()+1;h<=p.height()+4;h++) {
                String block=plan.at(x,h,z);
                assertEquals("air",block,x+","+h+","+z+" above "+token);
            }
            if(p.station()!=null && p.station().low()==0)
                for(int h=-1;h>=-5;h--)assertEquals("air",plan.at(x,h,z));
        }
    }
    @Test void operatorTrackAndButtons() {
        assertEquals(12,plan.track.stations().size());
        for(var s:plan.track.stations()){
            assertEquals("gold_block",plan.at(DEATH_X,4,s.buttonZ()));
            assertTrue(plan.at(DEATH_X,5,s.buttonZ()).startsWith("stone_button["));
        }
        for(int z=4;z<=242;z++)for(int x=12;x<=15;x++) {
            assertNotEquals("air",plan.at(x,4,z));
            for(int h=5;h<=8;h++)assertEquals("air",plan.at(x,h,z));
        }
    }
    @Test void measuredFootprintAndStablePalette() {
        assertTrue(plan.blockCount()>1_000_000L);
        assertTrue(plan.mapChunks()<512);
        assertEquals("air",plan.colors().getFirst());
        for(int i=0;i<6;i++)
            assertNotEquals("air",plan.at(0,0,gate(i)+1));
    }
}
