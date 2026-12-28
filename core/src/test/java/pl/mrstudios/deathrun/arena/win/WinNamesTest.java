package pl.mrstudios.deathrun.arena.win;

import org.bukkit.map.MinecraftFont;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WinNamesTest {
    @Test void customMapsNeverCrashOnOfflineNamesOrColorInstructions() {
        var f=MinecraftFont.Font;
        assertEquals("Lab01", WinMapManager.supportedName(f,"Lab01"));
        for (String s : new String[]{"","山水","a\n","§7foo","abcdefghijklmnopq"})
            assertEquals("PLAYER",WinMapManager.supportedName(f,s));
    }
}
