package pl.mrstudios.deathrun.classic.death;

import org.junit.jupiter.api.Test;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static pl.mrstudios.deathrun.classic.death.DeathNavigatorService.Action.*;
import static pl.mrstudios.deathrun.classic.death.DeathNavigatorService.*;

class NavigationPulseTest {
    @Test void repeatsDoNotExtendTheWindow() {
        UUID user=UUID.randomUUID();
        try {
            assertTrue(acceptNavigation(user,NEXT,3));
            assertFalse(acceptNavigation(user,NEXT,3));
            assertFalse(acceptNavigation(user,NEXT,200_000_003L));
            assertTrue(acceptNavigation(user,NEXT,245_000_003L));
        } finally { clearPlayer(user); }
    }
    @Test void reversedDirectionJumpAndTrapAreIndependent() {
        UUID user=UUID.randomUUID();
        try {
            assertTrue(acceptNavigation(user,NEXT,1));
            assertTrue(acceptNavigation(user,PREVIOUS,2));
            assertTrue(acceptNavigation(user,JUMP,3));
            assertFalse(acceptNavigation(user,JUMP,4));
            assertTrue(acceptNavigation(user,ACTIVATE,5));
            assertTrue(acceptNavigation(user,ACTIVATE,6));
        } finally { clearPlayer(user); }
    }
    @Test void separateOperatorsAndRounds() {
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        try {
            assertTrue(acceptNavigation(a,NEXT,0));
            assertTrue(acceptNavigation(b,NEXT,0));
            clearPlayer(a);
            assertTrue(acceptNavigation(a,NEXT,1));
            assertFalse(acceptNavigation(b,NEXT,1));
        } finally { clearPlayer(a);clearPlayer(b); }
    }
}
