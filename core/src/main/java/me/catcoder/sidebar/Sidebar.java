package me.catcoder.sidebar;

import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.*;

import java.util.*;
import java.util.function.Function;

/** Paper 26.2. Keep one private board per viewer and update only changed rows. */
public class Sidebar<T> {
    private final Plugin plugin;
    private final Component title;
    private final List<Function<Player,T>> lines = new ArrayList<>();
    private final Map<UUID,View> views = new LinkedHashMap<>();

    private Board prepared;

    private record View(Scoreboard previous, Board active) {}
    private static final class Board {
        final Scoreboard board;
        final Objective objective;
        final List<Component> values = new ArrayList<>();

        Board(Component heading) {
            board = Objects.requireNonNull(Bukkit.getScoreboardManager()).getNewScoreboard();
            objective = board.registerNewObjective("deathrun", Criteria.DUMMY, heading);
            objective.numberFormat(NumberFormat.blank());
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
        }

        // Vanilla 26.2 drops any score holder whose name begins with '#',
        // even when a visible customName is supplied. Dots separate our keys
        // from player names. Keep them stable when translating or refreshing.
        private static String rowKey(int index) { return "dr.line." + index; }

        void change(int index, Component next) {
            if (index == values.size()) {
                // The stable entry keys are never derived from translated strings,
                // so identical blanks and repeated labels remain distinct.
                Score score = objective.getScore(rowKey(index));
                score.customName(next);
                score.setScore(-index);
                values.add(next);
            } else if (!Objects.equals(next,values.get(index))) {
                objective.getScore(rowKey(index)).customName(next);
                values.set(index,next);
            }
        }
    }

    public Sidebar(Object title, Plugin plugin) {
        this.title = component(title);
        this.plugin = plugin;
    }

    /** Build the first empty board before the arrival that also saves gear and switches worlds.
     * No player or previous scoreboard may be held by an unused board. */
    public void prepareFirstBoard() {
        if (!views.isEmpty() || prepared != null) return;
        var fresh = new Board(title);
        for (int i=0; i<lines.size(); i++) fresh.change(i,Component.empty());
        prepared = fresh;
    }

    public void addViewer(Player player) {
        var id = player.getUniqueId();
        View v = views.get(id);
        if (v == null) {
            v = new View(player.getScoreboard(),prepared == null ? new Board(title) : prepared);
            prepared = null;
            views.put(id, v);
            render(player,v);
            if (views.get(id) == v && player.isOnline()) player.setScoreboard(v.active.board);
        } else if (player.getScoreboard() == v.active.board) render(player,v);
    }

    public void removeViewer(Player player) {
        View view = views.remove(player.getUniqueId());
        if (view != null && player.isOnline() && player.getScoreboard() == view.active.board)
            player.setScoreboard(view.previous);
    }
    public void addUpdatableLine(Function<Player,T> lineSupplier) {
        lines.add(Objects.requireNonNull(lineSupplier));
    }
    public BukkitTask updateLinesPeriodically(long delay,long period) {
        return Bukkit.getScheduler().runTaskTimer(plugin,this::updateLinesNow,delay,period);
    }

    public void destroy() {
        for (UUID id : List.copyOf(views.keySet())) {
            Player viewer = Bukkit.getPlayer(id);
            if (viewer != null) removeViewer(viewer);
        }
        views.clear();
        prepared=null;
    }

    private void updateLinesNow() {
        for (UUID id : List.copyOf(views.keySet())) {
            View view = views.get(id);
            if (view == null) continue;
            Player player = Bukkit.getPlayer(id);
            if (player == null || !player.isOnline()) {
                views.remove(id);
                continue;
            }
            if (player.getScoreboard() == view.active.board) render(player,view);
        }
    }

    private void render(Player player,View view) {
        for (int i=0;i<lines.size();i++) {
            Component next = component(lines.get(i).apply(player));
            if (views.get(player.getUniqueId()) != view) return;
            view.active.change(i,next);
        }
    }

    private static Component component(Object source) {
        if (source instanceof Component c) return c;
        if (source == null) return Component.empty();
        return LegacyComponentSerializer.legacySection().deserialize(String.valueOf(source));
    }
}
