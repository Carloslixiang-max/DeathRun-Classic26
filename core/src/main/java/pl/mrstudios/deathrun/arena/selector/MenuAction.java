package pl.mrstudios.deathrun.arena.selector;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.function.BiConsumer;

/** An inventory transaction must finish before we close it or enter another world. */
public final class MenuAction {
    private MenuAction() {}
    public static void select(Plugin plugin, InventoryClickEvent event, BiConsumer<Player,ItemStack> action) {
        event.setCancelled(true);
        var top = event.getView().getTopInventory();
        int slot = event.getRawSlot();
        if (!(event.getWhoClicked() instanceof Player player) || slot < 0 || slot >= top.getSize()
                || event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT
                || !player.getItemOnCursor().isEmpty()) return;
        var item = event.getCurrentItem();
        if (item == null || item.isEmpty()) return;
        var expected = item.clone();
        var owner = top.getHolder();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.isDead() || !player.getItemOnCursor().isEmpty()) return;
            var open = player.getOpenInventory().getTopInventory();
            if (owner != null && open.getHolder() == owner && expected.equals(open.getItem(slot)))
                action.accept(player, expected);
        });
    }
}
