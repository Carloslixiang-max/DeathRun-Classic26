package pl.mrstudios.deathrun.arena.sign;

import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pl.mrstudios.deathrun.api.arena.enums.GameState;
import pl.mrstudios.deathrun.arena.ArenaManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.io.File;

public class SignManager {

    private final Plugin plugin;
    private final pl.mrstudios.deathrun.config.Configuration configuration;
    private final ArenaManager arenaManager;
    private final File storageFile;

    private final Map<Location, QueueSign> signs = new ConcurrentHashMap<>();
    private final Map<String, LinkedHashSet<UUID>> queuedPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerQueue = new ConcurrentHashMap<>();
    private final java.util.Set<String> signWorlds = new java.util.HashSet<>();
    public boolean hasLocationIn(World w) {
        return w!=null && signWorlds.contains(w.getName().toLowerCase(java.util.Locale.ROOT));
    }
    private final AtomicInteger signIdSequence = new AtomicInteger(1);

    public SignManager(
            @NotNull Plugin plugin,
            @NotNull ArenaManager arenaManager,
            @NotNull pl.mrstudios.deathrun.config.Configuration configuration
    ) {
        this.plugin = plugin;
        this.arenaManager = arenaManager;
        this.configuration = configuration;
        this.storageFile = new File(this.plugin.getDataFolder(), "signs.yml");

        this.loadSigns();

        this.plugin.getServer().getScheduler().runTaskTimer(
                this.plugin,
                this::updateAllSigns,
                20L,
                20L
        );
    }

    public boolean mapExists(
            @NotNull String mapId
    ) {
        return this.resolveMapIdOrNull(mapId) != null;
    }

    public @Nullable QueueSign signAt(
            @NotNull Location location
    ) {
        return this.signs.get(location);
    }

    public @Nullable QueueSign signAt(
            @NotNull Block block
    ) {
        return this.signAt(block.getLocation());
    }

    public @NotNull QueueSign createJoinSign(
            @NotNull Location location,
            @NotNull String mapId
    ) {
        QueueSign sign = new QueueSign(this.signIdSequence.getAndIncrement(), QueueSignType.JOIN, this.normalizeMapId(mapId), location);
        if (!commitSign(location,sign)) throw new IllegalStateException("未写入跑酷告示牌，保留旧数据");
        this.signWorlds.add(location.getWorld().getName().toLowerCase(java.util.Locale.ROOT));
        this.signs.put(location, sign);
        return sign;
    }

    public @NotNull QueueSign createAutoJoinSign(
            @NotNull Location location
    ) {
        QueueSign sign = new QueueSign(this.signIdSequence.getAndIncrement(), QueueSignType.AUTOJOIN, null, location);
        if (!commitSign(location,sign)) throw new IllegalStateException("未写入跑酷告示牌，保留旧数据");
        this.signWorlds.add(location.getWorld().getName().toLowerCase(java.util.Locale.ROOT));
        this.signs.put(location, sign);
        return sign;
    }

    public @NotNull QueueSign createLeaveSign(
            @NotNull Location location
    ) {
        QueueSign sign = new QueueSign(this.signIdSequence.getAndIncrement(), QueueSignType.LEAVE, null, location);
        if (!commitSign(location,sign)) throw new IllegalStateException("未写入跑酷告示牌，保留旧数据");
        this.signWorlds.add(location.getWorld().getName().toLowerCase(java.util.Locale.ROOT));
        this.signs.put(location, sign);
        return sign;
    }

    public boolean removeSign(
            @NotNull Location location
    ) {
        if (!signs.containsKey(location) || !commitSign(location,null)) return false;
        return signs.remove(location)!=null;
    }

    public void shutdown() {
        // Edits are committed when made. A shutdown must never prune unloaded worlds.
        signs.clear();
    }

    public boolean queuePlayerToMap(
            @NotNull Player player,
            @NotNull String mapId
    ) {
        String normalizedMapId = this.resolveMapIdOrNull(mapId);
        if (normalizedMapId == null)
            return false;

        if (this.arenaManager.isMapLockedForEditing(normalizedMapId)) {
            player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(this.configuration.language().mapSelectorMapEditing));
            return false;
        }

        ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeByMapId(normalizedMapId);
        if (runtime == null)
            return false;

        // The owned course handles cold loading and capacity at a single admission point.
        if (pl.mrstudios.deathrun.harbor.Friends.COURSE.equals(normalizedMapId)
                && this.arenaManager.friends().harbor()) {
            var result=arenaManager.joinMap(player,normalizedMapId);
            return result==ArenaManager.JoinResult.JOINED || result==ArenaManager.JoinResult.PREPARING;
        }

        // Runtime construction/reload binds map locations once; joining only validates them.
        if (!this.arenaManager.isMapConfigured(runtime.map()))
            return false;

        GameState gameState = runtime.arena().getGameState();
        if (gameState != GameState.WAITING && gameState != GameState.STARTING)
            return false;

        int maxPlayers = this.arenaManager.maxPlayers(runtime.map());
        int current = runtime.arena().getUsers().size() + this.queuedPlayersCount(normalizedMapId);
        if (current >= maxPlayers)
            return false;

        if (this.arenaManager.runtimeForPlayer(player) != null) {
            player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(this.configuration.language().chatMessageQueueNeedsLeave));
            return false;
        }

        // Queue teleport is already a DeathRun mutation: journal the exact state first.
        if (!this.arenaManager.ensureSnapshot(player)) {
            player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(this.configuration.language().chatMessageQueueSaveFailed));
            return false;
        }

        this.leaveQueue(player);

        this.queuedPlayers
                .computeIfAbsent(normalizedMapId, (ignored) -> new LinkedHashSet<>())
                .add(player.getUniqueId());
        this.playerQueue.put(player.getUniqueId(), normalizedMapId);

        if (runtime.map().arenaWaitingLobbyLocation != null) {
            Location waitingLobby = runtime.map().arenaWaitingLobbyLocation;
            if (waitingLobby.getWorld() == null) {
                String worldName = runtime.map().world;
                World mapWorld = worldName == null || worldName.isBlank() ? null : this.plugin.getServer().getWorld(worldName);
                if (mapWorld == null) {
                    this.plugin.getLogger().severe("[DeathRun] Queue teleport cancelled for player " + player.getName()
                            + " on map " + normalizedMapId
                            + " because waiting lobby location has null world and configured world is unavailable.");
                    player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(this.configuration.language().chatMessageQueueWorldMissing));
                    this.leaveQueue(player);
                    this.arenaManager.restorePendingSnapshot(player);
                    return false;
                }

                waitingLobby = waitingLobby.clone();
                waitingLobby.setWorld(mapWorld);
                runtime.map().arenaWaitingLobbyLocation = waitingLobby;
            }

            if (!this.arenaManager.preparePlayerForWaiting(player, runtime.map())) {
                this.leaveQueue(player);
                boolean recovered = this.arenaManager.restorePendingSnapshot(player);
                player.sendMessage(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(recovered
                        ? this.configuration.language().chatMessageQueueTeleportFailed : this.configuration.language().chatMessageLeavePending));
                return false;
            }
        }

        return true;
    }

    public boolean queuePlayerToBestMap(
            @NotNull Player player
    ) {
        Optional<String> bestMap = this.bestJoinableMap();
        if (bestMap.isEmpty())
            return false;

        return this.queuePlayerToMap(player, bestMap.get());
    }

    public boolean leaveQueue(
            @NotNull Player player
    ) {
        String mapId = this.playerQueue.remove(player.getUniqueId());
        if (mapId == null)
            return false;

        LinkedHashSet<UUID> players = this.queuedPlayers.get(mapId);
        if (players == null)
            return false;

        boolean removed = players.remove(player.getUniqueId());
        if (players.isEmpty())
            this.queuedPlayers.remove(mapId);

        return removed;
    }

    public int queuedPlayersCount(
            @NotNull String mapId
    ) {
        LinkedHashSet<UUID> players = this.queuedPlayers.get(this.normalizeMapId(mapId));
        return players == null ? 0 : players.size();
    }

    public String queuedMap(Player player) {
        return playerQueue.get(player.getUniqueId());
    }
    public boolean isQueued(Player player) {
        return this.playerQueue.containsKey(player.getUniqueId());
    }

    public void clearQueueForMap(
            @NotNull String mapId
    ) {
        String normalizedMapId = this.normalizeMapId(mapId);
        LinkedHashSet<UUID> players = this.queuedPlayers.remove(normalizedMapId);
        if (players == null || players.isEmpty())
            return;

        for (UUID uniqueId : players) {
            this.playerQueue.remove(uniqueId);
            Player player = this.plugin.getServer().getPlayer(uniqueId);
            if (player != null && player.isOnline() && this.arenaManager.hasPendingSnapshot(player))
                this.arenaManager.restorePendingSnapshot(player);
        }
    }

    public @NotNull List<Player> drainAllQueuedPlayers() {
        LinkedHashSet<UUID> uniqueIds = new LinkedHashSet<>(this.playerQueue.keySet());
        this.queuedPlayers.clear();
        this.playerQueue.clear();

        List<Player> drainedPlayers = new ArrayList<>();
        for (UUID uniqueId : uniqueIds) {
            Player player = this.plugin.getServer().getPlayer(uniqueId);
            if (player != null && player.isOnline())
                drainedPlayers.add(player);
        }
        return drainedPlayers;
    }

    public @NotNull List<Player> drainQueuedPlayers(
            @NotNull String mapId,
            int maxCount
    ) {
        String normalizedMapId = this.normalizeMapId(mapId);
        LinkedHashSet<UUID> players = this.queuedPlayers.get(normalizedMapId);
        if (players == null || players.isEmpty() || maxCount <= 0)
            return List.of();

        List<Player> drainedPlayers = new ArrayList<>();
        Iterator<UUID> iterator = players.iterator();
        while (iterator.hasNext() && drainedPlayers.size() < maxCount) {
            UUID uniqueId = iterator.next();
            iterator.remove();
            this.playerQueue.remove(uniqueId);

            Player player = this.plugin.getServer().getPlayer(uniqueId);
            if (player == null || !player.isOnline())
                continue;

            drainedPlayers.add(player);
        }

        if (players.isEmpty())
            this.queuedPlayers.remove(normalizedMapId);

        return drainedPlayers;
    }

    public @NotNull Optional<String> bestJoinableMap() {
        Collection<ArenaManager.ArenaRuntime> runtimes = this.arenaManager.runtimes();
        return runtimes.stream()
                .filter(this.arenaManager::listed)
            .filter((runtime) -> !this.arenaManager.isMapLockedForEditing(runtime.mapId()))
                .filter((runtime) -> runtime.arena().getGameState() == GameState.WAITING || runtime.arena().getGameState() == GameState.STARTING)
                .filter((runtime) -> runtime.arena().getUsers().size() + this.queuedPlayersCount(runtime.mapId()) < this.arenaManager.maxPlayers(runtime.map()))
                .max(Comparator.comparingInt((runtime) -> runtime.arena().getUsers().size() + this.queuedPlayersCount(runtime.mapId())))
                .map(ArenaManager.ArenaRuntime::mapId);
    }

    public void updateAllSigns() {
        Iterator<Map.Entry<Location, QueueSign>> iterator = this.signs.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Location, QueueSign> entry = iterator.next();
            QueueSign queueSign = entry.getValue();
            boolean autoJoinSign = queueSign.type() == QueueSignType.AUTOJOIN;

            Location pos=entry.getKey();
            if (!pos.isWorldLoaded() || !pos.getWorld().isChunkLoaded(pos.getBlockX()>>4,pos.getBlockZ()>>4)) continue;
            changed=false;
            Block block = pos.getBlock();
            if (!(block.getState() instanceof Sign sign)) {
                iterator.remove();
                continue;
            }

            if (queueSign.type() == QueueSignType.LEAVE) {
                this.setLine(sign, 0, "&c[DR]");
                this.setLine(sign, 1, this.configuration.language().signLeaveQueue);
                this.setLine(sign, 2, "");
                this.setLine(sign, 3, this.configuration.language().signRightClick);
                if (changed) sign.update(false,false);
                continue;
            }

            String mapId = queueSign.type() == QueueSignType.JOIN
                    ? Objects.requireNonNullElse(queueSign.mapId(), "")
                    : this.bestJoinableMap().orElse("");

            ArenaManager.ArenaRuntime runtime = this.arenaManager.runtimeByMapId(mapId);
            if (runtime == null) {
                this.setLine(sign, 0, autoJoinSign ? "&8[" + this.configuration.language().signAutoJoin + "]" : "&8[" + this.configuration.language().signNotJoinable + "]");
                this.setLine(sign, 1, autoJoinSign ? "&7" + this.configuration.language().signNoMaps : "&7" + this.configuration.language().signUnknown);
                this.setLine(sign, 2, "");
                this.setLine(sign, 3, "");
                //this.setLine(sign, 2, "&7- / -");
                //this.setLine(sign, 3, "&7• " + this.configuration.language().signInGame + " •");
                if (changed) sign.update(false,false);
                continue;
            }

            int max = this.arenaManager.maxPlayers(runtime.map());
            int current = Math.min(max, runtime.arena().getUsers().size() + this.queuedPlayersCount(runtime.mapId()));
            String mapName = runtime.map().name == null || runtime.map().name.isBlank() ? runtime.mapId() : runtime.map().name;

            if (runtime.arena().getGameState() == GameState.ENDING) {
                this.setLine(sign, 0, "&4█ █ █ █ █");
                this.setLine(sign, 1, autoJoinSign ? "&4[" + this.configuration.language().signAutoJoin + "]" : "&4[" + this.configuration.language().signRestarting + "]");
                this.setLine(sign, 2, autoJoinSign ? "&4" + this.configuration.language().signRestarting : mapName);
                this.setLine(sign, 3, "&4█ █ █ █ █");
                if (changed) sign.update(false,false);
                continue;
            }

            if (runtime.arena().getGameState() == GameState.PLAYING) {
                this.setLine(sign, 0, autoJoinSign ? "&8[" + this.configuration.language().signAutoJoin + "]" : "&8[" + this.configuration.language().signNotJoinable + "]");
                this.setLine(sign, 1, autoJoinSign ? "&7" + this.configuration.language().signRandomMap : mapName);
                this.setLine(sign, 2, "&f" + current + "/" + max);
                this.setLine(sign, 3, "&7• " + this.configuration.language().signInGame + " •");
                if (changed) sign.update(false,false);
                continue;
            }

            if (current >= max) {
                this.setLine(sign, 0, autoJoinSign ? "&4[" + this.configuration.language().signAutoFull + "]" : "&4[" + this.configuration.language().signFullPrefix + "-" + queueSign.id() + "]");
                this.setLine(sign, 1, autoJoinSign ? "&7" + this.configuration.language().signRandomMap : mapName);
                this.setLine(sign, 2, "&f" + max + "/" + max);
                this.setLine(sign, 3, "&5● " + this.configuration.language().signLobby + " ●");
                if (changed) sign.update(false,false);
                continue;
            }

            this.setLine(sign, 0, autoJoinSign ? "&1[" + this.configuration.language().signAutoJoin + "]" : "&1[" + this.configuration.language().signJoinPrefix + "-" + queueSign.id() + "]");
            this.setLine(sign, 1, autoJoinSign ? "&7" + this.configuration.language().signRandomMap : mapName);
            this.setLine(sign, 2, "&8" + current + "/" + max);
            this.setLine(sign, 3, "&5● " + this.configuration.language().signLobby + " ●");
            if (changed) sign.update(false,false);
        }
    }

    private boolean changed;
    private void setLine(
            @NotNull Sign sign,
            int line,
            @NotNull String content
    ) {
        String colored = ChatColor.translateAlternateColorCodes('&', content);
        if (colored.length() > 15)
            colored = colored.substring(0, 15);

        if (!colored.equals(sign.getLine(line))) {
            sign.setLine(line, colored);
            changed=true;
        }
    }

    private @NotNull String normalizeMapId(
            @NotNull String mapId
    ) {
        return mapId.toLowerCase(Locale.ROOT).replace(" ", "-");
    }

    private @Nullable String resolveMapIdOrNull(
            @NotNull String source
    ) {
        String normalized = this.normalizeMapId(source);

        ArenaManager.ArenaRuntime direct = this.arenaManager.runtimeByMapId(normalized);
        if (direct != null)
            return direct.mapId();

        return this.arenaManager.runtimes().stream()
                .filter((runtime) -> {
                    String mapName = runtime.map().name;
                    if (mapName == null || mapName.isBlank())
                        return false;

                    return this.normalizeMapId(mapName).equals(normalized);
                })
                .findFirst()
                .map(ArenaManager.ArenaRuntime::mapId)
                .orElse(null);
    }

    public enum QueueSignType {
        JOIN,
        AUTOJOIN,
        LEAVE
    }

    public record QueueSign(
            int id,
            @NotNull QueueSignType type,
            @Nullable String mapId,
            @NotNull Location location
    ) {}

    public void loadSigns() {
        this.signs.clear();
        this.signWorlds.clear();

        if (!java.nio.file.Files.isRegularFile(this.storageFile.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))
            return;

        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(this.storageFile);
            ConfigurationSection section = yaml.getConfigurationSection("signs");
            if (section == null)
                return;

            int maxId = 0;
            for (String key : section.getKeys(false)) {
                ConfigurationSection signSection = section.getConfigurationSection(key);
                if (signSection == null || !validLocation(signSection))
                    continue;
                maxId = Math.max(maxId,signSection.getInt("id",0));

                String typeRaw = signSection.getString("type", "");
                QueueSignType type;
                try {
                    type = QueueSignType.valueOf(typeRaw);
                } catch (Exception ignored) {
                    continue;
                }

                String worldName = signSection.getString("world", "");
                this.signWorlds.add(worldName.toLowerCase(java.util.Locale.ROOT));
                World world = this.plugin.getServer().getWorld(worldName);
                if (world == null)
                    continue;

                int x = signSection.getInt("x");
                int y = signSection.getInt("y");
                int z = signSection.getInt("z");
                int id = signSection.getInt("id", 0);
                String mapId = signSection.getString("map-id");

                Location location = new Location(world, x, y, z);
                this.signs.put(location, new QueueSign(id, type, mapId, location));
                maxId = Math.max(maxId, id);
            }

            this.signIdSequence.set(Math.max(1, maxId + 1));
        } catch (Exception exception) {
            this.plugin.getLogger().warning("Failed to load signs.yml: " + exception.getMessage());
        }
    }

    /** Only edit the selected sign. Unloaded worlds and unknown records belong to the owner. */
    private boolean commitSign(Location where, @Nullable QueueSign replacement) {
        try {
            World world = where.getWorld();
            if (world == null) return false;
            YamlConfiguration yaml = new YamlConfiguration();
            var path=storageFile.toPath();
            if (java.nio.file.Files.exists(path)) {
                if (!java.nio.file.Files.isRegularFile(path,java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    throw new IllegalArgumentException("signs.yml is not a regular file");
                yaml.load(storageFile);
            }
            ConfigurationSection signs = yaml.getConfigurationSection("signs");
            if (signs==null && yaml.contains("signs")) throw new IllegalArgumentException("unrecognized sign data");
            if (signs!=null) {
                for (String key : new ArrayList<>(signs.getKeys(false))) {
                    var old = signs.getConfigurationSection(key);
                    if (old != null && world.getName().equals(old.getString("world"))
                            && validLocation(old)
                            && where.getBlockX()==old.getInt("x") && where.getBlockY()==old.getInt("y")
                            && where.getBlockZ()==old.getInt("z")) signs.set(key,null);
                }
            }
            if (replacement!=null) {
                int next=0;
                while(yaml.contains("signs."+next)) next++;
                String base="signs."+next+".";
                yaml.set(base+"id",replacement.id());
                yaml.set(base+"type",replacement.type().name());
                yaml.set(base+"map-id",replacement.mapId());
                yaml.set(base+"world",world.getName());
                yaml.set(base+"x",where.getBlockX());
                yaml.set(base+"y",where.getBlockY());
                yaml.set(base+"z",where.getBlockZ());
            }
            var tmp=java.nio.file.Files.createTempFile(path.getParent(),"signs-",".part");
            try {
                yaml.save(tmp.toFile());
                java.nio.file.Files.move(tmp,path,java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } finally { java.nio.file.Files.deleteIfExists(tmp); }
            return true;
        } catch (Exception ex) {
            plugin.getLogger().warning("Could not safely update signs.yml: "+ex.getMessage());
            return false;
        }
    }
    private boolean validLocation(ConfigurationSection section) {
        return section.isInt("x") && section.isInt("y") && section.isInt("z");
    }

}
