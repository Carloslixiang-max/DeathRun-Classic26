package pl.mrstudios.deathrun.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pl.mrstudios.deathrun.config.impl.LanguageConfiguration;
import java.nio.file.Path;
import java.nio.file.Files;
import static org.junit.jupiter.api.Assertions.*;

class ChineseLanguageMigrationTest {
    @Test void setupHelpAddsMissingCommandsOnceAndPreservesCustomLines() {
        var language = new LanguageConfiguration();
        language.commandHelpSetupLines = java.util.List.of("自定义设置说明", "/dr runnerstart <map> 我的说明");
        assertTrue(ConfigurationFactory.upgradeSetupHelp(language));
        assertEquals("自定义设置说明",language.commandHelpSetupLines.getFirst());
        assertEquals("/dr runnerstart <map> 我的说明",language.commandHelpSetupLines.get(1));
        assertEquals(3,language.commandHelpSetupLines.size());
        assertTrue(language.commandHelpSetupLines.get(2).contains("/dr cp setspawn "));
        assertFalse(ConfigurationFactory.upgradeSetupHelp(language));
    }
    @TempDir Path directory;
    @Test void existingEnglishTextIsBackedUpAndChinesePersistsWithoutResettingOptions() throws Exception {
        Path file = directory.resolve("language.yml");
        Files.writeString(file, "arena-roles-runner-name: Runner\n");
        LanguageConfiguration language = new LanguageConfiguration();
        language.arenaRolesRunnerName = "Runner";
        language.arenaScoreboardEnabled = false;
        language.arenaScoreboardUpdateTicks = 42;
        assertTrue(ConfigurationFactory.upgradeChineseText(language, file));
        assertEquals("arena-roles-runner-name: Runner\n", Files.readString(directory.resolve("language.yml.before-chinese-v3.bak")));
        assertTrue(language.arenaRolesRunnerName.contains("跑酷者"));
        assertFalse(language.arenaScoreboardEnabled);
        assertEquals(42, language.arenaScoreboardUpdateTicks);
        assertEquals(3, language.chineseTextRevision);
        language.arenaRolesRunnerName = "自定义跑酷者";
        assertFalse(ConfigurationFactory.upgradeChineseText(language, file));
        assertEquals("自定义跑酷者", language.arenaRolesRunnerName);
    }
}
