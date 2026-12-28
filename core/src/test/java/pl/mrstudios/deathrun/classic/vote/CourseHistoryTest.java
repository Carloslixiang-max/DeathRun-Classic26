package pl.mrstudios.deathrun.classic.vote;

import java.util.*;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class CourseHistoryTest {
    @TempDir Path directory;
    CourseHistory load(){return new CourseHistory(directory,Logger.getLogger("test"));}
    @Test void noVotesRotateAndEqualVotesPreferOldestEvenAfterRestart(){
        CourseHistory h=load();
        Map<String,Integer> options=Map.of("kite",0,"garden",0,"bell",0);
        for(String expected:List.of("bell","garden","kite","bell")){
            assertEquals(expected,h.choose(options));
            assertEquals(expected,h.choose(options));
            h.started(expected);h=load();
        }
        assertEquals("garden",h.choose(Map.of("kite",2,"garden",2,"bell",1)));
        assertEquals("bell",h.choose(Map.of("kite",2,"garden",2,"bell",3)));
        assertEquals("kite",h.choose(Map.of("kite",1,"bell",1)));
    }
    @Test void junkFilesRetainedAndInvalidIdsNotPersisted()throws Exception {
        var p=directory.resolve("started-courses.txt");
        var h=load();h.started("../bad-key");assertFalse(Files.exists(p));
        Files.writeString(p,"do not overwrite");
        h=load();h.started("a");
        assertEquals("b",h.choose(Map.of("a",0,"b",0)));
        assertEquals("do not overwrite",Files.readString(p));
    }
}
