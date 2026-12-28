package pl.mrstudios.deathrun.harbor;

import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;
import pl.mrstudios.deathrun.api.arena.user.IUser;
import pl.mrstudios.deathrun.arena.ArenaManager;
import pl.mrstudios.deathrun.arena.ArenaManager.ArenaRuntime;
import pl.mrstudios.deathrun.classic.death.DeathNavigatorService;

import java.util.List;

import static org.bukkit.event.EventPriority.HIGHEST;

/** Scoped to the verified, owned course instance. No cross-world movement hooks on other maps. */
final class KiteGuard implements Listener, Runnable {
    private final ArenaManager rooms;
    private final World world;
    private final SkyPath course;
    private final String id;
    private final DeathNavigatorService navigator;
    private final GatePlaques plaques;
    private final Plugin owner;

    KiteGuard(ArenaManager rooms, World world, Plugin plugin) {
        this.rooms = rooms;
        this.owner = plugin;
        this.plaques = new GatePlaques(world);
        this.world = world;
        this.course=SkyCourse.of(world);
        this.id=course==null ? Friends.COURSE:course.id;
        this.navigator = new DeathNavigatorService(plugin);
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    public void enter(PlayerTeleportEvent event) {
        var dest = event.getTo();
        if (dest == null || dest.getWorld() != world) return;
        Player player = event.getPlayer();
        if (rooms.permitsTravel(player, dest)) return;
        if (player.getGameMode() == GameMode.SPECTATOR && player.hasPermission("deathrun.harbor.observe")) return;
        event.setCancelled(true);
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    public void fluid(BlockFromToEvent event) {
        if (event.getBlock().getWorld() == world) event.setCancelled(true);
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    public void place(BlockPlaceEvent event) {
        if (event.getBlock().getWorld() == world) event.setCancelled(true);
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    public void mine(BlockBreakEvent event) {
        if (event.getBlock().getWorld() == world) event.setCancelled(true);
    }

    @EventHandler(priority = HIGHEST)
    public void decorations(PlayerInteractEvent event) {
        var block = event.getClickedBlock();
        if (block == null || block.getWorld() != world || event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        // Never swing a trapdoor, rotate a sign, use a held tool or power the
        // underlying redstone. The registered main-hand control handles its own event.
        if (block.getType() == Material.STONE_BUTTON && (course==null ? block.getX() == KiteRoute.DEATH_X : course.at(block.getX(),block.getY()-KiteRoute.Y,block.getZ())!=null)) {
            ArenaRuntime rt = rooms.runtimeForPlayer(event.getPlayer());
            IUser user = rt == null ? null : rt.arena().getUser(event.getPlayer());
            if (user != null && user.getRole() == pl.mrstudios.deathrun.api.arena.user.enums.Role.DEATH
                    && event.getHand() == org.bukkit.inventory.EquipmentSlot.HAND) return;
        }
        event.setCancelled(true);
    }

    @EventHandler public void dispose(org.bukkit.event.server.PluginDisableEvent e) {
        if (e.getPlugin()==owner) plaques.remove();
    }

    @Override public void run() {
        plaques.tick(world.getPlayerCount()>0);
        ArenaRuntime rt = rooms.runtimeByMapId(id);
        if (rt == null || rt.arena().getUsers().isEmpty()
                || rt.map().arenaWaitingLobbyLocation.getWorld() != world) return;
        for (var user : List.copyOf(rt.arena().getUsers())) {
            Player p = user.asBukkit();
            if (p == null || !p.isOnline() || p.isDead() || rooms.isRecoveryBlocked(p)
                    || rooms.isRunnerRespawning(p) || rooms.runtimeForPlayer(p) != rt) continue;
            if (p.getWorld() != world) {
                rooms.leaveCurrentMap(p, true);
                continue;
            }
            Location at = p.getLocation();
            double x = at.getX(), y = at.getY(), z = at.getZ();
            switch (rt.arena().getGameState()) {
                case WAITING, STARTING -> {
                    if (!KiteBounds.foyer(x, y, z)) returnSafely(p, rt, KiteCourse.openSpot(world,p));
                }
                case PLAYING -> {
                    switch (user.getRole()) {
                        case DEATH -> {
                            if (!(course==null ? KiteBounds.balcony(x,y,z):course.balcony(x,y-KiteRoute.Y,z)) && !navigator.jump(p, rt)
                                    && rooms.runtimeForPlayer(p) == rt) rooms.leaveCurrentMap(p, true);
                        }
                        case SPECTATOR -> {
                            checkView(p,rt,x,y,z);
                        }
                        case RUNNER -> {
                            if (user.isEliminated()) {
                                checkView(p,rt,x,y,z);
                                break;
                            }
                            if (rt.service().barrierTimerForDisplay() > 0) {
                                if (!KiteBounds.staging(x, y, z) && user.getCheckpoint() != null)
                                    returnSafely(p, rt, user.getCheckpoint().spawn());
                            } else if (!(course==null?KiteBounds.race(x,y,z):course.race(x,y-KiteRoute.Y,z))) {
                                rooms.fellFromCourse(p, world);
                            }
                        }
                        default -> { }
                    }
                }
                case ENDING -> {
                    checkView(p,rt,x,y,z);
                }
            }
        }
    }

    private void checkView(Player p,ArenaRuntime rt,double x,double y,double z) {
        if(course==null) {
            if(!KiteBounds.view(x,y,z))returnSafely(p,rt,KiteCourse.gallery(world));
        } else if(x < -40 || x>132 || z< -42 || z>132 || y < KiteRoute.Y-12 || y>KiteRoute.Y+62) {
            returnSafely(p,rt,SkyCourse.gallery(world));
        }
    }

    private void returnSafely(Player p, ArenaRuntime rt, Location target) {
        if (target.getWorld() != world || !rooms.teleportRunnerToCheckpoint(p, target)) {
            if (rooms.runtimeForPlayer(p) == rt) rooms.leaveCurrentMap(p, true);
            return;
        }
        if (rooms.runtimeForPlayer(p) == rt) {
            p.setVelocity(new Vector());
            p.setFallDistance(0);
        }
    }
}
