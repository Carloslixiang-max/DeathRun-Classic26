package pl.mrstudios.deathrun.harbor;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class OperatorRotationTest {
    @Test void rolesAcrossPartySizes() {
        assertEquals(List.of(0,0,1,1,1,1,1,2,2), java.util.stream.IntStream.rangeClosed(0,8)
                .map(Friends::deaths).boxed().toList());
        assertFalse(Friends.OFF.includes(Friends.COURSE));
        var options = new Friends(true,Set.of("winter"),2,20,5,240,10);
        assertTrue(options.includes("WINTER"));
        assertTrue(options.includes(Friends.COURSE));
        assertFalse(options.includes("summer"));
    }

    @Test void repeatedRoundsRespectRotationRegardlessOfOrder() {
        var random = new Random(1260510);
        for (int n=2;n<=8;n++) {
            var party=new ArrayList<UUID>();
            for(int i=0;i<n;i++)party.add(new UUID(0,i));
            var counts=new int[n];
            var roll=new OperatorRotation();
            for(int j=0;j<144;j++) {
                Collections.shuffle(party,random);
                int k=Friends.deaths(n);
                roll.choose(party,k,random); // countdown cancelled
                var chosen=roll.choose(party,k,random);
                assertEquals(k,chosen.size());
                roll.started(chosen);
                for(var id:chosen)counts[(int)id.getLeastSignificantBits()]++;
                var dist=Arrays.stream(counts).summaryStatistics();
                assertTrue(dist.getMax()-dist.getMin()<=1,"n="+n+" j="+j+" counts="+Arrays.toString(counts));
            }
        }
    }

    @Test void invalidSettingsAndDuplicateMembershipAreRejected() {
        assertThrows(IllegalArgumentException.class,()->new Friends(true,Set.of("lobby"),2,20,5,240,10));
        assertThrows(IllegalArgumentException.class,()->new Friends(true,Set.of("A"),2,20,5,240,10));
        assertThrows(IllegalArgumentException.class,()->new Friends(true,Set.of(),1,20,5,240,10));
        var id=UUID.randomUUID();
        assertThrows(IllegalArgumentException.class,()->new OperatorRotation().choose(List.of(id,id),1,new Random()));
    }
}
