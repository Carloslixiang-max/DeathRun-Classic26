package pl.mrstudios.deathrun.config;

import eu.okaeri.configs.OkaeriConfig;
import eu.okaeri.configs.yaml.bukkit.YamlBukkitConfigurer;
import eu.okaeri.configs.yaml.bukkit.serdes.SerdesBukkit;
import org.jetbrains.annotations.NotNull;
import pl.mrstudios.deathrun.config.serdes.PluginSerdes;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Files;
import pl.mrstudios.deathrun.config.impl.LanguageConfiguration;

import static eu.okaeri.configs.ConfigManager.create;

public record ConfigurationFactory(
        @NotNull Path directory
) {

    public <CONFIG extends OkaeriConfig> CONFIG produce(
            @NotNull Class<CONFIG> clazz,
            @NotNull String file
    ) {
        return produce(clazz, this.directory.resolve(file).toFile());
    }

    public <CONFIG extends OkaeriConfig> CONFIG produce(
            @NotNull Class<CONFIG> clazz,
            @NotNull File file
    ) {
        CONFIG config = create(clazz, (initializer) ->
                initializer.withConfigurer(new YamlBukkitConfigurer(), new SerdesBukkit(), new PluginSerdes())
                        .withBindFile(file)
                        .saveDefaults()
                        // Map worlds are loaded later by ArenaManager. Saving here would
                        // serialize unresolved Locations without their world references.
                        .load(!pl.mrstudios.deathrun.config.impl.MapConfiguration.class.isAssignableFrom(clazz))
        );
        if (config instanceof LanguageConfiguration language) {
            boolean changed=upgradeChineseText(language,file.toPath());
            changed |= upgradeSetupHelp(language);
            var rules=language.chatMessageArenaRules.stream()
                    .map(line -> line.replace("初始 <green>2 条生命</green>","初始 <green><startLives> 条生命</green>"))
                    .toList();
            if (!rules.equals(language.chatMessageArenaRules)) { language.chatMessageArenaRules=rules; changed=true; }
            if(changed) config.save();
        }
        return config;
    }

    /** Append newly available setup commands without replacing existing customized help. */
    public static boolean upgradeSetupHelp(LanguageConfiguration language) {
        var lines = new java.util.ArrayList<>(language.commandHelpSetupLines);
        boolean changed = false;
        for (String command : java.util.List.of("/dr runnerstart ", "/dr cp setspawn ")) {
            if (lines.stream().anyMatch(line -> line.contains(command))) continue;
            new LanguageConfiguration().commandHelpSetupLines.stream()
                    .filter(line -> line.contains(command)).findFirst().ifPresent(lines::add);
            changed = true;
        }
        if (changed) language.commandHelpSetupLines = lines;
        return changed;
    }

    public static boolean upgradeChineseText(LanguageConfiguration language, Path file) {
        if (language.chineseTextRevision >= 3)
            return false;
        try {
            Path backup = file.resolveSibling(file.getFileName() + ".before-chinese-v3.bak");
            if (Files.exists(file) && !Files.exists(backup))
                Files.copy(file, backup);
            LanguageConfiguration defaults = new LanguageConfiguration();
            for (var field : LanguageConfiguration.class.getFields()) {
                if (field.getType() == String.class || field.getType() == java.util.List.class)
                    field.set(language, field.get(defaults));
            }
            language.chineseTextRevision = 3;
            return true;
        } catch (java.io.IOException | ReflectiveOperationException exception) {
            throw new IllegalStateException("Cannot upgrade Chinese text safely", exception);
        }
    }


}
