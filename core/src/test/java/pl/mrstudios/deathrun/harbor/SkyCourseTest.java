package pl.mrstudios.deathrun.harbor;

import org.junit.jupiter.api.Test;
import java.util.*;
import static java.lang.Math.*;
import static org.junit.jupiter.api.Assertions.*;
import static pl.mrstudios.deathrun.harbor.SkyPath.*;

class SkyCourseTest {
    static void clear(SkyScene s,int x,int h,int z) {
        assertNotEquals("air",s.at(x,h,z));
        assertEquals("air",s.at(x,h+1,z));
        assertEquals("air",s.at(x,h+2,z));
    }
    @Test void controlsAreSeparateAndLookBackAtTheExactButton() {
        for(var c:SkyPath.values()) {
            var s=new SkyScene(c);
            assertEquals(12,c.devices.size());
            for(var b:c.devices) {
                var l=b.leg();
                int u=b.sign()*(SIDE+2),d=b.d()+1;
                assertSame(b,c.at(b.bx(),b.by(),b.bz()));
                assertTrue(s.at(b.bx(),b.by(),b.bz()).startsWith("stone_button["));
                assertEquals("gold_block",s.at(b.bx(),b.by()-1,b.bz()));
                double X=b.bx()+.5+b.sign()*1.74*l.dz(),Z=b.bz()+.5-b.sign()*1.74*l.dx();
                assertTrue(b.onDeck(X,b.by(),Z));
                assertFalse(c.race(X,b.by(),Z));
                clear(s,l.X(u,d),b.by()-1,l.Z(u,d));
                for(var other:c.devices)if(b!=other) {
                    assertFalse(other.onDeck(X,b.by(),Z));
                    assertTrue(hypot(other.bx()-b.bx(),other.bz()-b.bz())>8);
                }
            }
        }
    }
    @Test void clearStartCheckpointSpawnsAndTriggerVolumes() {
        for(var c:SkyPath.values()){
            var s=new SkyScene(c);
            for(int x=-6;x<=8;x+=2)clear(s,x,4,-27);
            for(int z:new int[]{0,2})for(int x:new int[]{-2,0,2})clear(s,x,0,z);
            for(int x=-5;x<=5;x++)for(int h=1;h<=6;h++)assertEquals("barrier",s.at(x,h,5));
            for(var l:c.path){
                for(int d=GATE-1;d<=GATE+2;d++)for(int u=-4;u<=4;u++)
                    clear(s,l.X(u,d),l.Y(d),l.Z(u,d));
                assertTrue(c.race(l.x()+.5,l.h()+1,l.z()+.5));
                assertFalse(c.race(l.x()+.5,l.h()-3,l.z()+.5));
            }
            for(var b:c.devices)for(int d=b.d();d<=b.d()+3;d++)for(int u=-4;u<=4;u++){
                var l=b.leg();int x=l.X(u,d),z=l.Z(u,d);
                clear(s,x,b.base(),z);
                assertEquals("air",s.at(x,b.base()-1,z));
            }
        }
    }
    @Test void landingCorridorsAndWarmChunksStayBounded(){
        for(var c:SkyPath.values()){
            var s=new SkyScene(c);
            var warm=new HashSet<>(c.warm());
            assertEquals(c.warm().size(),warm.size());
            assertTrue(warm.size()<60);
            for(var l:c.path)for(int d=0;d<=LEN;d++)for(int u=-5;u<=5;u++) {
                int x=l.X(u,d),z=l.Z(u,d);
                assertTrue(warm.contains(new Grid(x>>4,z>>4)));
                if((d==21 || d==25) && abs(u)<=4)
                    assertEquals("air",s.at(x,l.Y(d),z));
            }
            for(var b:c.devices)assertTrue(warm.contains(new Grid(b.bx()>>4,b.bz()>>4)));
            assertEquals("air",s.at(400,7,400));
            assertEquals("air",s.at(0,-57,0));
            assertTrue(s.blocks()>500_000 && s.chunks()<300);
        }
        assertNull(SkyPath.byId("kite-harbor"));
        assertNotEquals(BELLS.path,DIAL.path);
    }
    @Test void identicalSeededGeometryOnRebuild(){
        for(var c:SkyPath.values()){
            var a=new SkyScene(c);var b=new SkyScene(c);
            assertEquals(a.colors(),b.colors());
            for(int x=-14;x<=14;x++)for(int z=-14;z<=14;z++)assertArrayEquals(a.chunk(x,z),b.chunk(x,z));
        }
    }
}
