package pl.mrstudios.deathrun.plugin;

import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.net.URI;
import java.nio.file.*;

import static net.kyori.adventure.text.format.NamedTextColor.*;

/**
 * The source is on a network server. No file is hosted by the game. An explicit
 * player request opens a virtual book. The choice to follow the link is theirs.
 */
public final class SourceOffer {
    private SourceOffer() {}

    static final URI REVISION = URI.create("https://github.com/Carloslixiang-max/DeathRun-Classic26/tree/sanjie-sj24");
    public static final Component HINT = Component.text("本版源码  ", GRAY)
            .append(Component.text("/dr source", AQUA))
            .decoration(TextDecoration.ITALIC, false);

    static URI read(Path file) throws IOException {
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > 1024)
            throw new IOException("invalid source notice");
        String text = Files.readString(file).strip();
        URI uri;
        try { uri = URI.create(text); }
        catch (IllegalArgumentException malformed) { throw new IOException("invalid URL"); }
        // This address is public. No private links, credentials or signed queries.
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || uri.getPort() > 65535 || uri.getPort() == 0)
            throw new IOException("invalid URL");
        return uri;
    }

    static Book book(URI custom) {
        URI uri = custom == null ? REVISION : custom;
        String action = "github.com".equalsIgnoreCase(uri.getHost()) ? "打开 GitHub" : "打开源码页";
        Component page = Component.text("死神跑酷", DARK_RED).decorate(TextDecoration.BOLD)
                .append(Component.text("\nAGPL-3.0\n\n", DARK_GRAY).decoration(TextDecoration.BOLD, false))
                .append(Component.text("免费查看或下载\n此版本的完整源码\n和构建说明。\n\n", BLACK)
                        .decoration(TextDecoration.BOLD, false))
                .append(Component.text(action, DARK_BLUE).decorate(TextDecoration.UNDERLINED)
                        .hoverEvent(Component.text(uri.getHost(), WHITE))
                        .clickEvent(ClickEvent.openUrl(uri.toASCIIString())));
        return Book.book(Component.text("死神跑酷 · 源码"), Component.text("DeathRun"), java.util.List.of(page));
    }

    public static Book create(Plugin owner) {
        try { return book(read(owner.getDataFolder().toPath().resolve("source-url.txt"))); }
        catch (IOException invalid) {
            owner.getLogger().warning("自定义源码地址无效。已使用本版本默认的公开源码页。");
            return book(null);
        }
    }
}
