package pl.mrstudios.deathrun.arena.selector;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import pl.mrstudios.deathrun.api.arena.enums.GameState;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.config.Configuration;
import pl.mrstudios.deathrun.config.impl.MapConfiguration;

import java.util.List;

import static java.lang.Math.max;
import static java.lang.Math.min;
import static java.lang.String.valueOf;
import static net.kyori.adventure.text.minimessage.MiniMessage.miniMessage;

public class MapSelectorService {

    private final Plugin plugin;
    private final Configuration configuration;
    private final ArenaManager arenaManager;
    private final NamespacedKey mapIdKey;

    public MapSelectorService(
            @NotNull Plugin plugin,
            @NotNull Configuration configuration,
            @NotNull ArenaManager arenaManager
    ) {
        this.plugin = plugin;
        this.configuration = configuration;
        this.arenaManager = arenaManager;
        this.mapIdKey = new NamespacedKey(plugin, "selector-map-id");
    }

    public void open(
            @NotNull Player player
    ) {
        if (arenaManager.isRecoveryBlocked(player) || arenaManager.runtimeForPlayer(player) != null) return;
        List<MapConfiguration.MapDefinition> maps = this.arenaManager.availableMaps();
        if (maps.isEmpty()) {
            player.sendMessage(miniMessage().deserialize(configuration.language().commandMessageNoMapsConfigured));
            return;
        }
        int size = min(max(((maps.size() + 8) / 9) * 9, 9), 54);

        SelectorInventoryHolder holder = new SelectorInventoryHolder();
        Inventory inventory = Bukkit.createInventory(holder, size, this.configuration.language().mapSelectorTitle);
        holder.bind(inventory);
        for (int i = 0; i < maps.size() && i < size; i++) {
            MapConfiguration.MapDefinition map = maps.get(i);
            inventory.setItem(i, this.mapItem(map, this.currentPlayersForMap(map), this.maxPlayersForMap(map)));
        }

        player.openInventory(inventory);
    }

    public boolean isSelectorInventory(
            @NotNull Inventory inventory
    ) {
        return isMapSelectorInventory(inventory);
    }

    public static boolean isMapSelectorInventory(@NotNull Inventory inventory) {
        return inventory.getHolder() instanceof SelectorInventoryHolder;
    }

    public void select(org.bukkit.event.inventory.InventoryClickEvent event) {
        MenuAction.select(plugin, event, this::handleClick);
    }

    public void handleClick(
            @NotNull Player player,
            @Nullable ItemStack item
    ) {
        if (item == null)
            return;

        ItemMeta meta = item.getItemMeta();
        if (meta == null)
            return;

        String mapId = meta.getPersistentDataContainer().get(this.mapIdKey, PersistentDataType.STRING);
        if (mapId == null)
            return;

        MapConfiguration.MapDefinition map = this.arenaManager.resolveMap(mapId);
        if (map == null) {
            player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorMapUnavailable));
            return;
        }

        ArenaManager.JoinResult result = this.arenaManager.joinMap(player, mapId);
        switch (result) {
            case PREPARING -> player.sendMessage(miniMessage().deserialize(
                    "<aqua>正在预载赛道。请留在附近，输入 /dr leave 可取消。"));
            case JOINED -> player.sendMessage(miniMessage().deserialize(
                    this.configuration.language().mapSelectorMapSelected.replace("<map>", this.mapName(map))
            ));

            case ALREADY_IN_MAP -> player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorAlreadyJoined));
            case MAP_NOT_READY -> player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorMapNotReady));
            case MAP_FULL -> player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorMapFull));
            case MATCH_IN_PROGRESS -> player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorMapInProgress));
            case MAP_EDITING -> player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorMapEditing));
            default -> player.sendMessage(miniMessage().deserialize(this.configuration.language().mapSelectorMapUnavailable));
        }

        player.closeInventory();
    }

    private int currentPlayersForMap(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        String mapId = map.id;
        if (mapId == null || mapId.isBlank())
            return 0;

        return this.arenaManager.playersInMap(mapId);
    }

    private int maxPlayersForMap(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        return this.arenaManager.maxPlayers(map);
    }

    private @NotNull ItemStack mapItem(
            @NotNull MapConfiguration.MapDefinition map,
            int currentPlayers,
            int maxPlayers
    ) {
        ItemStack item = new ItemStack(this.itemMaterial(map));
        ItemMeta meta = item.getItemMeta();

        String mapName = map.name == null || map.name.isBlank() ? "Unnamed" : map.name;
        String creator = map.creator == null || map.creator.isBlank() ? "Unknown" : map.creator;
        String worldName = map.world == null || map.world.isBlank() ? "unknown" : map.world;
        String status = this.mapStatus(map);

        meta.displayName(miniMessage().deserialize(
                this.configuration.language().mapSelectorMapName.replace("<name>", mapName)
        ));

        List<Component> lore = this.configuration.language().mapSelectorMapLore.stream()
                .map((line) -> line
                        .replace("<creator>", creator.replace("<", "").replace(">", ""))
                        .replace("<world>", worldName)
                        .replace("<players>", valueOf(currentPlayers))
                        .replace("<maxPlayers>", valueOf(maxPlayers))
                        .replace("<status>", status)
                )
                .map(miniMessage()::deserialize)
                .toList();

        var details = new java.util.ArrayList<>(lore);
        details.add(pl.mrstudios.deathrun.plugin.SourceOffer.HINT);
        meta.lore(details);
        if (map.id != null)
            meta.getPersistentDataContainer().set(this.mapIdKey, PersistentDataType.STRING, map.id);

        item.setItemMeta(meta);
        return item;
    }

    private @NotNull String mapStatus(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (map.arenaSetupEnabled)
            return this.configuration.language().mapSelectorStatusDisabled;

        if (map.arenaWaitingLobbyLocation == null)
            return this.configuration.language().mapSelectorStatusMissingLobby;

        if (!this.arenaManager.selectable(map))
            return this.configuration.language().mapSelectorStatusNotReady;

        if (map.id != null && this.arenaManager.isMapLockedForEditing(map.id))
            return this.configuration.language().mapSelectorStatusEditing;

        ArenaManager.ArenaRuntime runtime = map.id == null ? null : this.arenaManager.runtimeByMapId(map.id);
        if (runtime != null && (runtime.arena().getGameState() == GameState.PLAYING || runtime.arena().getGameState() == GameState.ENDING))
            return this.configuration.language().mapSelectorStatusInProgress;

        return this.configuration.language().mapSelectorStatusAvailable;
    }

    private @NotNull Material itemMaterial(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        if (map.arenaSetupEnabled)
            return Material.BARRIER;

        if (map.arenaWaitingLobbyLocation == null || !this.arenaManager.selectable(map))
            return Material.YELLOW_CONCRETE;

        if (map.id != null && this.arenaManager.isMapLockedForEditing(map.id))
            return Material.ORANGE_CONCRETE;

        ArenaManager.ArenaRuntime runtime = map.id == null ? null : this.arenaManager.runtimeByMapId(map.id);
        if (runtime != null && (runtime.arena().getGameState() == GameState.PLAYING || runtime.arena().getGameState() == GameState.ENDING))
            return Material.RED_CONCRETE;

        return Material.LIME_CONCRETE;
    }

    private @NotNull String mapName(
            @NotNull MapConfiguration.MapDefinition map
    ) {
        return map.name == null || map.name.isBlank() ? "Unnamed" : map.name;
    }

    private static final class SelectorInventoryHolder implements InventoryHolder {
        private Inventory inventory;

        private void bind(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return java.util.Objects.requireNonNull(this.inventory, "selector inventory not bound");
        }
    }

}
