package pl.mrstudios.deathrun.harbor;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.time.Duration;
import static org.junit.jupiter.api.Assertions.*;

final class CoursePreloadTest {
    private static final long SECOND=1_000_000_000L;
    private static CoursePreload kite(){return new CoursePreload(36,Duration.ofSeconds(180));}

    @Test void startingLaterDoesNotConsumeBudget() throws Exception {
        var budget=kite();
        // 70 seconds of another plugin's work preceded first tick. Cross the
        // original 180s deadline with real progress still arriving.
        budget.tick(70*SECOND,0);
        budget.tick(168*SECOND,8);
        budget.tick(180*SECOND,20);
        budget.tick(197*SECOND,36);
    }
    @Test void stalledWorkCannotKeepExtendingTheDeadline() throws Exception {
        var budget=kite();
        long first=3_600*SECOND;
        budget.tick(first,0);
        budget.tick(first+25*SECOND,1);
        budget.tick(first+205*SECOND-1,1);
        var ex=assertThrows(IOException.class,()->budget.tick(first+205*SECOND,1));
        assertTrue(ex.getMessage().contains("停滞"));
        assertTrue(ex.getMessage().contains("1/36"));
    }
    @Test void dripFeedingCannotRunForever() throws Exception {
        var budget=kite();
        for(int i=0;i<6;i++)budget.tick(i*100*SECOND,i);
        var ex=assertThrows(IOException.class,()->budget.tick(600*SECOND,6));
        assertTrue(ex.getMessage().contains("总时限"));
    }
    @Test void independentClocksAndClockWraparound() throws Exception {
        var a=kite();
        var b=new CoursePreload(44, Duration.ofMinutes(4));
        long t=Long.MAX_VALUE-SECOND;
        a.tick(t,0);b.tick(t,0);
        assertThrows(IOException.class,()->a.tick(t+180*SECOND,0));
        b.tick(t+180*SECOND,0);
        b.tick(t+235*SECOND,26);
        b.tick(t+252*SECOND,44);
    }
    @Test void invalidProgressRejected() throws Exception {
        var b=kite();
        b.tick(15,2);
        assertThrows(IOException.class,()->b.tick(16,1));
        assertThrows(IOException.class,()->b.tick(17,37));
        assertThrows(IOException.class,()->kite().tick(8,-1));
        assertThrows(IllegalArgumentException.class,()->new CoursePreload(36,Duration.ZERO));
        assertThrows(IllegalArgumentException.class,()->new CoursePreload(0,Duration.ofSeconds(30)));
    }
}
