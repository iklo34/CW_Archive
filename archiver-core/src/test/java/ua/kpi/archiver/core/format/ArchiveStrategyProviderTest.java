package ua.kpi.archiver.core.format;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.adapter.ToolPaths;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.security.PasswordVault;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ArchiveStrategyProviderTest {

    private final ToolPaths noTools = new ToolPaths(null, null, null, null);
    private final ArchiveStrategyProvider provider = ArchiveStrategyProvider.withDefaults(noTools, new PasswordVault());

    @Test
    void choosesStrategyByExtension() {
        assertInstanceOf(ZipStrategy.class, provider.forFile(Path.of("a.ZIP")));
        assertInstanceOf(TarGzStrategy.class, provider.forFile(Path.of("dir/a.tgz")));
        assertInstanceOf(RarStrategy.class, provider.forFile(Path.of("a.rar")));
        assertInstanceOf(AceStrategy.class, provider.forFile(Path.of("a.ace")));
        assertThrows(IllegalArgumentException.class, () -> provider.forFile(Path.of("a.7z")));
    }

    @Test
    void everyFactoryCreatesStrategyOfItsFormat() {
        for (ArchiveFormat format : ArchiveFormat.values()) {
            assertEquals(format, provider.forFormat(format).format());
        }
    }

    @Test
    void capabilitiesReflectMissingTools() {
        assertEquals(FormatCapabilities.unavailable(), provider.forFormat(ArchiveFormat.RAR).capabilities());
        assertEquals(FormatCapabilities.unavailable(), provider.forFormat(ArchiveFormat.ACE).capabilities());

        ArchiveStrategyProvider readOnly = ArchiveStrategyProvider.withDefaults(
                new ToolPaths(null, Path.of("unrar"), Path.of("unace"), null), new PasswordVault());
        assertEquals(FormatCapabilities.readOnly(), readOnly.forFormat(ArchiveFormat.RAR).capabilities());
        assertEquals(FormatCapabilities.readOnly(), readOnly.forFormat(ArchiveFormat.ACE).capabilities());
    }

    @Test
    void newFactoryReplacesRegisteredOne() {
        ArchiveStrategy custom = new ZipStrategy();
        provider.register(new ArchiveStrategyFactory() {
            @Override
            public ArchiveFormat format() {
                return ArchiveFormat.ZIP;
            }

            @Override
            public ArchiveStrategy createStrategy() {
                return custom;
            }
        });
        assertSame(custom, provider.forFile(Path.of("x.zip")));
    }

    @Test
    void settingsOverrideDetectedTools() {
        ToolPaths fromSettings = new ToolPaths(Path.of("my/rar"), null, null, null);
        ToolPaths merged = fromSettings.orElse(new ToolPaths(Path.of("auto/rar"), Path.of("auto/unrar"), null, null));
        assertEquals(Path.of("my/rar"), merged.rar());
        assertEquals(Path.of("auto/unrar"), merged.unrar());
    }
}
