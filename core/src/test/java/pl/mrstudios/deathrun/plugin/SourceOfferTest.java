package pl.mrstudios.deathrun.plugin;
import java.io.IOException;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SourceOfferTest {
    @TempDir Path home;
    @Test void pointsToThisRevisionWithoutOwnerAction() {
        var book=SourceOffer.book(null);
        assertEquals(1,book.pages().size());
        var page=book.pages().getFirst();
        var action=page.children().getLast().clickEvent();
        assertNotNull(action);
        assertEquals(net.kyori.adventure.text.event.ClickEvent.Action.OPEN_URL, action.action());
        assertEquals(net.kyori.adventure.text.event.ClickEvent.openUrl(
                "https://github.com/Carloslixiang-max/DeathRun-Classic26/tree/sanjie-sj24"), action);
        assertNull(SourceOffer.HINT.clickEvent());
    }
    @Test void forksCanPointToTheirOwnCorrespondingSource() {
        var uri=java.net.URI.create("https://source.example.org/own-fork.zip");
        var link=SourceOffer.book(uri).pages().getFirst().children().getLast().clickEvent();
        assertNotNull(link);
        assertEquals(net.kyori.adventure.text.event.ClickEvent.openUrl(uri.toASCIIString()),link);
    }
    @Test void allowsPlainOwnerSuppliedDownloadLink() throws Exception {
        Path f=home.resolve("source-url.txt");
        assertNull(SourceOffer.read(f));
        Files.writeString(f,"https://source.example.org/版本.zip\n");
        assertEquals("source.example.org", SourceOffer.read(f).getHost());
    }
    @Test void noInlineCredentialsOrQueryData() throws Exception {
        Path f=home.resolve("test");
        for(String test: new String[]{"", "html", "http://example.test",
                "file:///etc/hosts", "https://a@source.test/download",
                "https://source.test/?id=test","https://source.test/#fragment",
                "https://source.test/\nhttps://other.test", "https://test:69000/","a".repeat(1025)}) {
            Files.writeString(f,test);
            assertThrows(IOException.class,()->SourceOffer.read(f));
        }
        assertThrows(IOException.class,()->SourceOffer.read(home));
        assertThrows(IOException.class,()->SourceOffer.read(Files.createSymbolicLink(home.resolve("link"),f)));
    }
}
