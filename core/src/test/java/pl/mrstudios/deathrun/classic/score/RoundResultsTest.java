package pl.mrstudios.deathrun.classic.score;
import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

final class RoundResultsTest {
    private final RoundResults score=new RoundResults();
    private final UUID r=new UUID(0,1),s=new UUID(0,2),d=new UUID(0,3),e=new UUID(0,4);
    @BeforeEach void start(){ score.start(List.of(r,s),List.of(d,e)); }
    @Test void firstKeepsVictoryAfterLeavingAndDuplicateFinishSignals() {
        score.finish(e);score.finish(r);score.finish(r);score.finish(s);
        assertEquals(Map.of(r,true,s,false,d,false,e,false),score.settle(Set.of(s,d,e)));
        assertEquals(Map.of(),score.settle(Set.of(s,d,e)));
    }
    @Test void allDeathPlayersStillPresentWinIfNoRunnerFinished() {
        assertEquals(Map.of(r,false,s,false,d,true,e,true),score.settle(Set.of(r,d,e)));
    }
    @Test void earlyDeathDepartureCannotCollectVictory() {
        assertEquals(Map.of(r,false,s,false,d,true,e,false),score.settle(Set.of(r,d)));
    }
    @Test void stopThenReuseDoesNotCarryFirstPlaceOrPayAgain() {
        score.finish(s);score.cancel();
        assertTrue(score.settle(Set.of(s,d)).isEmpty());
        score.start(List.of(s),List.of(d));
        assertEquals(Map.of(s,false,d,true),score.settle(Set.of(s,d)));
    }
}
