package pl.mrstudios.deathrun.classic.death;

import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.deathrun.arena.ArenaManager;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DeathNavigatorService {

    private static final Map<UUID, Integer> SELECTED_TRAP = new ConcurrentHashMap<>();
    private final NamespacedKey actionKey;
    private record Press(Action action,long at) {}
    private static final Map<UUID,Press> NAVIGATION = new ConcurrentHashMap<>();

    // A single short right-click on a slow client can send a burst of use-item
    // events. Throttle just identical navigation pulses, keeping the original
    // timestamp so a held arrow still advances. Trap cooldowns are independent.
    public static boolean acceptNavigation(UUID id, Action action, long now) {
        if (action == Action.ACTIVATE) return true;
        Press last=NAVIGATION.get(id);
        if (last!=null && last.action()==action && now-last.at()<245_000_000L) return false;
        NAVIGATION.put(id,new Press(action,now));
        return true;
    }

    public DeathNavigatorService(@NotNull Plugin plugin) {
        this.actionKey = new NamespacedKey(plugin, "death_control");
    }

    public void prepareDeath(@NotNull Player player) {
        player.getInventory().setItem(0, item(Material.ARROW, "<yellow>上一个机关</yellow>", Action.PREVIOUS));
        player.getInventory().setItem(1, item(Material.BLAZE_POWDER, "<red>激活机关</red>", Action.ACTIVATE));
        player.getInventory().setItem(2, item(Material.BLAZE_POWDER, "<red>激活机关</red>", Action.ACTIVATE));
        player.getInventory().setItem(3, item(Material.BLAZE_POWDER, "<red>激活机关</red>", Action.ACTIVATE));
        player.getInventory().setItem(4, item(Material.ECHO_SHARD, "<aqua>抵达机关</aqua>", Action.JUMP));
        player.getInventory().setItem(5, item(Material.BLAZE_POWDER, "<red>激活机关</red>", Action.ACTIVATE));
        player.getInventory().setItem(6, item(Material.BLAZE_POWDER, "<red>激活机关</red>", Action.ACTIVATE));
        player.getInventory().setItem(7, item(Material.BLAZE_POWDER, "<red>激活机关</red>", Action.ACTIVATE));
        player.getInventory().setItem(8, item(Material.ARROW, "<yellow>下一个机关</yellow>", Action.NEXT));
        NAVIGATION.remove(player.getUniqueId());
        SELECTED_TRAP.put(player.getUniqueId(), 0);
    }

    public Action actionOf(ItemStack item) {
        if (item == null || !item.hasItemMeta())
            return null;
        String raw = item.getItemMeta().getPersistentDataContainer().get(this.actionKey, PersistentDataType.STRING);
        if (raw == null)
            return null;
        try { return Action.valueOf(raw); } catch (IllegalArgumentException ignored) { return null; }
    }

    public int selectedIndex(@NotNull Player player, @NotNull ArenaManager.ArenaRuntime runtime) {
        int size = runtime.map().arenaTraps.size();
        if (size <= 0)
            return -1;
        return Math.floorMod(SELECTED_TRAP.getOrDefault(player.getUniqueId(), 0), size);
    }

    public static void select(@NotNull Player player, int index) {
        if (index >= 0) SELECTED_TRAP.put(player.getUniqueId(), index);
    }

    public int previous(@NotNull Player player, @NotNull ArenaManager.ArenaRuntime runtime) {
        int current = selectedIndex(player, runtime);
        if (current < 0) return -1;
        int next = Math.floorMod(current - 1, runtime.map().arenaTraps.size());
        SELECTED_TRAP.put(player.getUniqueId(), next);
        return next;
    }

    public int next(@NotNull Player player, @NotNull ArenaManager.ArenaRuntime runtime) {
        int current = selectedIndex(player, runtime);
        if (current < 0) return -1;
        int next = Math.floorMod(current + 1, runtime.map().arenaTraps.size());
        SELECTED_TRAP.put(player.getUniqueId(), next);
        return next;
    }

    public boolean jump(@NotNull Player player, @NotNull ArenaManager.ArenaRuntime runtime) {
        int index = selectedIndex(player, runtime);
        if (index < 0)
            return false;

        Location button = runtime.map().arenaTraps.get(index).getButton();
        if (button == null || button.getWorld() == null)
            return false;

        Location target = pl.mrstudios.deathrun.classic.tobee.ToBeeCandidateProfileService.MAP_ID.equalsIgnoreCase(runtime.mapId())
                ? pl.mrstudios.deathrun.classic.tobee.ToBeeCandidateProfileService.controlLanding(button.getWorld(), button)
                : pl.mrstudios.deathrun.harbor.KiteCourse.harbor(button.getWorld())
                  ? pl.mrstudios.deathrun.harbor.KiteCourse.control(button)
                  : pl.mrstudios.deathrun.harbor.SkyCourse.owns(button.getWorld())
                  ? pl.mrstudios.deathrun.harbor.SkyCourse.control(button)
                  : this.safeLandingNear(button, player.getLocation().getYaw(), player.getLocation().getPitch());
        var user = runtime.arena().getUser(player);
        if (target == null || !player.teleport(target.clone())
                || runtime.arena().getUser(player) != user) return false;
        var actual = player.getLocation();
        if (!target.getWorld().equals(actual.getWorld()) || actual.distanceSquared(target) > 1.0) return false;
        player.setVelocity(new org.bukkit.util.Vector());
        player.setFallDistance(0);
        return true;
    }

    private Location safeLandingNear(@NotNull Location button, float yaw, float pitch) {
        int baseX = button.getBlockX();
        int baseY = button.getBlockY();
        int baseZ = button.getBlockZ();

        int[][] offsets = {
                {0, 1, 0},
                {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1},
                {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1},
                {1, 0, 1}, {1, 0, -1}, {-1, 0, 1}, {-1, 0, -1},
                {0, 2, 0}
        };

        for (int[] offset : offsets) {
            int x = baseX + offset[0];
            int y = baseY + offset[1];
            int z = baseZ + offset[2];

            Location target = new Location(button.getWorld(), x + 0.5, y, z + 0.5, yaw, pitch);
            if (pl.mrstudios.deathrun.classic.runner.SpawnSafety.isSafe(target)) return target;
        }

        return null;
    }

    public @NotNull String selectionLabel(@NotNull Player player, @NotNull ArenaManager.ArenaRuntime runtime) {
        int index = this.selectedIndex(player, runtime);
        if (index < 0)
            return "没有机关";

        if (pl.mrstudios.deathrun.harbor.Friends.COURSE.equals(runtime.mapId())
                && pl.mrstudios.deathrun.harbor.KiteCourse.harbor(runtime.map().arenaWaitingLobbyLocation.getWorld()))
            return "机关 " + (index + 1) + "/" + runtime.map().arenaTraps.size() + " · "
                    + pl.mrstudios.deathrun.harbor.KiteRoute.trapName(index);
        var course=pl.mrstudios.deathrun.harbor.SkyPath.byId(runtime.mapId());
        if (course!=null && pl.mrstudios.deathrun.harbor.SkyCourse.of(player.getWorld())==course)
            return "机关 "+(index+1)+"/12 · "+course.tools.get(index);
        var trap = runtime.map().arenaTraps.get(index);
        String type = trap.getClass().getSimpleName();
        if (type.startsWith("Trap"))
            type = type.substring(4);
        type = switch (type) {
            case "DisappearingParkour" -> "断桥";
            case "GlassFloor" -> "碎裂玻璃";
            case "KnockBack" -> "横风";
            case "LaunchPlayers" -> "弹射板";
            case "Giant" -> "巨像";
            case "FireTrail" -> "焰径";
            case "TNT" -> "定时炸药";
            case "Quicksand" -> "流沙";
            case "BlockReplace" -> "石障";
            case "AppearingBlocks" -> "浮现石阵";
            case "Particles" -> "火星阵";
            case "FireSnake" -> "火蛇";
            case "FireFloor" -> "燃烧地板";
            case "Arrows" -> "火焰箭";
            case "DisappearingBlocks" -> "消失方块";
            case "Flood" -> "洪水";
            case "Minefield" -> "雷区";
            case "WallSpawn" -> "随机墙壁";
            case "DropTNT" -> "落下炸药";
            default -> "机关";
        };
        return "机关 " + (index + 1) + "/" + runtime.map().arenaTraps.size() + " · " + type;
    }

    public static void clearPlayer(@NotNull UUID playerId) {
        SELECTED_TRAP.remove(playerId);
        NAVIGATION.remove(playerId);
    }

    private ItemStack item(Material material, String name, Action action) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MiniMessage.miniMessage().deserialize(name));
        meta.getPersistentDataContainer().set(this.actionKey, PersistentDataType.STRING, action.name());
        item.setItemMeta(meta);
        return item;
    }

    public enum Action { PREVIOUS, NEXT, JUMP, ACTIVATE }
}
