package pl.mrstudios.deathrun.harbor;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** A separate, opt-in profile. Never rewrite global or legacy map settings. */
public record Friends(boolean harbor, Set<String> maps, int minimum, int gather, int barrier, int seconds, int lives) {
    public static final String COURSE = "kite-harbor";
    public static final Friends OFF = new Friends(false,Set.of(),2,20,5,240,10);
    private static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,64}");
    public Friends {
        maps = Set.copyOf(maps);
        if (minimum < 2 || minimum > 6 || gather < 3 || gather > 90 || barrier < 3 || barrier > 30
                || seconds < 90 || seconds > 600 || lives < 1 || lives > 50)
            throw new IllegalArgumentException("小场规则数值越界");
        if (maps.stream().anyMatch(s -> !ID.matcher(s).matches() || s.equals(COURSE)
                || s.equals("lobby") || s.equals("leave") || s.equals("default")))
            throw new IllegalArgumentException("旧赛道清单中有无效或保留的地图名");
    }
    public boolean includes(String id) {
        String name = id == null ? "" : id.toLowerCase(Locale.ROOT);
        return COURSE.equals(name) ? harbor : maps.contains(name);
    }
    public static int deaths(int people) {
        return people < 2 ? 0 : people < 7 ? 1 : 2;
    }
    public static Friends load(Plugin plugin) {
        Path file=plugin.getDataFolder().toPath().resolve("friends.yml");
        if (Files.notExists(file,LinkOption.NOFOLLOW_LINKS)) return OFF;
        try {
            if (!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS) || Files.size(file)>65536)
                throw new IllegalArgumentException("文件类型或长度异常");
            var y=new YamlConfiguration();
            y.load(file.toFile());
            var keys=Set.of("format","harbor","maps","minimum","gather","barrier","seconds","lives");
            if (!y.getKeys(false).equals(keys) || y.getInt("format")!=1 || !y.isBoolean("harbor")
                    || !y.isList("maps")) throw new IllegalArgumentException("请对照示例核对字段");
            for (String key:List.of("format","minimum","gather","barrier","seconds","lives"))
                if (!y.isInt(key)) throw new IllegalArgumentException("需要整数 "+key);
            Set<String> ids=new TreeSet<>();
            for (Object value:Objects.requireNonNull(y.getList("maps"))) {
                if (!(value instanceof String name) || !ids.add(name))
                    throw new IllegalArgumentException("地图名无效或重复");
            }
            return new Friends(y.getBoolean("harbor"), ids, y.getInt("minimum"), y.getInt("gather"),
                    y.getInt("barrier"), y.getInt("seconds"), y.getInt("lives"));
        } catch (Exception invalid) {
            plugin.getLogger().warning("[DeathRun] 小场未启用，旧赛道保留原配置。"+invalid.getMessage());
            return OFF;
        }
    }
}

