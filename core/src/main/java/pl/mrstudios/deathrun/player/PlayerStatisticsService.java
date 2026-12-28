package pl.mrstudios.deathrun.player;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.util.*;
import java.util.logging.Logger;

/** One atomic save per settled race. Invalid legacy files are left untouched. */
public final class PlayerStatisticsService {
    private final Path path;
    private final Logger logger;
    private final Map<UUID, StatsEntry> statsByPlayer = new java.util.concurrent.ConcurrentHashMap<>();
    private final YamlConfiguration data = new YamlConfiguration();
    private boolean dirty;
    private boolean available;

    public PlayerStatisticsService(@NotNull Plugin plugin) {
        this.path = plugin.getDataFolder().toPath().resolve("player-stats.yml");
        this.logger = plugin.getLogger();
        this.available = load();
    }

    public int getWins(@NotNull UUID id) { return statsByPlayer.getOrDefault(id, StatsEntry.EMPTY).wins(); }
    public int getLosses(@NotNull UUID id) { return statsByPlayer.getOrDefault(id, StatsEntry.EMPTY).losses(); }
    public boolean available() { return available; }
    public boolean saved() { return available && !dirty; }
    public void incrementWins(@NotNull UUID id) { record(Map.of(id, true)); }
    public void incrementLosses(@NotNull UUID id) { record(Map.of(id, false)); }

    public void record(Map<UUID, Boolean> result) {
        if (!available || result.isEmpty()) return;
        result.forEach((id, win) -> {
            var previous = statsByPlayer.getOrDefault(id, StatsEntry.EMPTY);
            var next = new StatsEntry(increment(previous.wins(), win), increment(previous.losses(), !win));
            statsByPlayer.put(id, next);
            data.set("players."+id+".wins", next.wins());
            data.set("players."+id+".losses", next.losses());
        });
        dirty = true;
        save();
    }

    private static int increment(int v, boolean increase) {
        return increase && v < Integer.MAX_VALUE ? v+1 : v;
    }

    public void save() {
        if (!available || !dirty) return;
        Path temp = null;
        try {
            if (Files.isSymbolicLink(path) || Files.isSymbolicLink(path.getParent()))
                throw new java.io.IOException("unexpected symbolic link");
            temp = Files.createTempFile(path.getParent(),"stats-", ".tmp");
            data.save(temp.toFile());
            try (var ch = FileChannel.open(temp, StandardOpenOption.WRITE)) { ch.force(true); }
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            dirty = false;
        } catch (Exception failure) {
            logger.severe("[DeathRun] 保存战绩失败，保留原件，下一次结算或关服时重试。"+failure.getMessage());
        } finally {
            if (temp != null) try { Files.deleteIfExists(temp); } catch (java.io.IOException ignored) {}
        }
    }

    private boolean load() {
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return true;
        try {
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                throw new java.io.IOException("unexpected stats path");
            data.load(path.toFile());
            if (!data.contains("players")) return true;
            var players = Objects.requireNonNull(data.getConfigurationSection("players"), "players section missing");
            for (String key : players.getKeys(false)) {
                var id = UUID.fromString(key);
                if (!id.toString().equals(key) || !players.isConfigurationSection(key))
                    throw new IllegalArgumentException("invalid player section");
                statsByPlayer.put(id, new StatsEntry(counter(key,"wins"), counter(key,"losses")));
            }
            return true;
        } catch (Exception invalid) {
            statsByPlayer.clear();
            logger.severe("[DeathRun] player-stats.yml 无法读取，暂停统计，原件已保留。"+invalid.getClass().getSimpleName());
            return false;
        }
    }

    private int counter(String id,String field) {
        String key = "players."+id+"."+field;
        if (!data.contains(key)) return 0;
        if (!data.isInt(key) || data.getInt(key) < 0) throw new IllegalArgumentException("invalid counter");
        return data.getInt(key);
    }
    private record StatsEntry(int wins, int losses) {
        private static final StatsEntry EMPTY = new StatsEntry(0,0);
    }
}
