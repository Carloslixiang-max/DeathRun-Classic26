package pl.mrstudios.deathrun.harbor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class KiteWorldTest {
    @TempDir Path root;
    private final UUID main = UUID.randomUUID();
    private final UUID match = UUID.randomUUID();
    Path home() {return root.resolve("dimensions");}
    Path folder() {return home().resolve("sjrun/kite_port_v1");}
    Path ticket() {return root.resolve("kite-port.v1.owner");}
    Path mark() {return folder().resolve(".sjrun-owner");}
    String receipt() {return "SJ-KITE-PORT-1\n"+main+"\n"+match+"\n";}
    UUID read() throws IOException {return KiteWorld.verify(home(),folder(),ticket(),main);}
    void issued() throws IOException {
        Files.createDirectories(folder());
        Files.writeString(mark(), receipt());
        Files.writeString(ticket(), receipt());
    }
    @Test void neverAdoptUnmarkedDataOrRebuildAMissingRegisteredWorld() throws IOException {
        Files.createDirectories(home());
        assertNull(read());
        Files.createDirectories(folder());
        Path data=folder().resolve("unrelated");
        Files.writeString(data,"keep");
        assertThrows(IOException.class,this::read);
        assertEquals("keep",Files.readString(data));
        Files.delete(data);
        Files.delete(folder());
        Files.writeString(ticket(),receipt());
        assertThrows(IOException.class,this::read);
        assertFalse(Files.exists(folder()));
    }
    @Test void bothMarkersAndMainWorldMustMatch() throws IOException {
        issued();
        assertEquals(match,read());
        assertThrows(IOException.class,()->KiteWorld.verify(home(),folder(),ticket(),UUID.randomUUID()));
        Files.writeString(ticket(),receipt()+"changed");
        assertThrows(IOException.class,this::read);
        assertEquals(receipt(),Files.readString(mark()));
    }
    @Test void refuseLinksInParentsAndInsideRegionFolders() throws IOException {
        issued();
        Path old=Files.createDirectory(root.resolve("old"));
        Files.createSymbolicLink(folder().resolve("region"),old);
        assertThrows(IOException.class,this::read);
        Files.delete(folder().resolve("region"));
        Files.move(folder().getParent(),old.resolve("n"));
        Files.createSymbolicLink(folder().getParent(),old.resolve("n"));
        assertThrows(IOException.class,this::read);
        assertEquals(receipt(),Files.readString(old.resolve("n/kite_port_v1/.sjrun-owner")));
    }
    @Test void supportBothPaperWorldPathLayouts(){
        assertEquals(home(),KiteWorld.dimensions(root));
        assertEquals(home(),KiteWorld.dimensions(home().resolve("minecraft/overworld")));
    }
    @Test void raceClock(){
        assertEquals("00:00",KiteHud.clock(-1));
        assertEquals("04:00",KiteHud.clock(240));
        assertEquals("10:00",KiteHud.clock(600));
        assertEquals("00:09",KiteHud.clock(9));
    }
}
