package pl.mrstudios.deathrun.command;

import dev.rollczi.litecommands.bukkit.BukkitCommandsRegistry;
import org.bukkit.command.*;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * plugin.yml already owns this PluginCommand and all its aliases. Installing
 * a second command object for /dr stranded /deathrun on a help-only executor.
 * Bind the parser to the existing object, with Bukkit retaining ownership,
 * top-level permission handling and namespaced fallback routing.
 */
public final class DeathRunCommandRegistry implements BukkitCommandsRegistry {
    private final JavaPlugin plugin;
    private PluginCommand root;
    private CommandExecutor route;
    private TabCompleter suggestions;

    public DeathRunCommandRegistry(JavaPlugin plugin) { this.plugin=plugin; }

    @Override public boolean register(String name, String prefix, Command dispatcher) {
        if (!"dr".equalsIgnoreCase(name))
            throw new IllegalArgumentException("Only the declared DeathRun root can be bound");
        PluginCommand entry=plugin.getCommand("dr");
        if (entry==null || entry.getPlugin()!=plugin || !entry.getName().equals("dr"))
            throw new IllegalStateException("Missing DeathRun command declaration");
        root=entry;
        route=(sender,command,label,args)->dispatcher.execute(sender,"dr",args);
        suggestions=(sender,command,label,args)->dispatcher.tabComplete(sender,"dr",args);
        root.setExecutor(route);
        root.setTabCompleter(suggestions);
        return true;
    }

    @Override public void unregister(String name, String prefix) {
        if (root==null || !root.getName().equalsIgnoreCase(name)) return;
        if (root.getExecutor()==route) root.setExecutor(null);
        if (root.getTabCompleter()==suggestions) root.setTabCompleter(null);
        root=null;
    }
}
