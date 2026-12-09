package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.engine.ToolPaths;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.security.PasswordVault;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Зберігає фабрики форматів і обирає потрібну за форматом або розширенням файлу. */
public class ArchiveStrategyProvider {

    private final Map<ArchiveFormat, ArchiveStrategyFactory> factories = new EnumMap<>(ArchiveFormat.class);

    public static ArchiveStrategyProvider withDefaults(ToolPaths tools, PasswordVault passwords) {
        ArchiveStrategyProvider provider = new ArchiveStrategyProvider();
        provider.register(new ZipStrategyFactory(passwords));
        provider.register(new TarGzStrategyFactory());
        provider.register(new RarStrategyFactory(tools, passwords));
        provider.register(new AceStrategyFactory(tools));
        return provider;
    }

    public void register(ArchiveStrategyFactory factory) {
        factories.put(factory.format(), factory);
    }

    public ArchiveStrategy forFormat(ArchiveFormat format) {
        ArchiveStrategyFactory factory = factories.get(format);
        if (factory == null) {
            throw new IllegalArgumentException("Формат " + format.displayName() + " не зареєстровано");
        }
        return factory.createStrategy();
    }

    public ArchiveStrategy forFile(Path file) {
        String name = file.getFileName().toString();
        return forFormat(ArchiveFormat.fromFileName(name)
                .orElseThrow(() -> new IllegalArgumentException("Невідомий формат архіву: " + name)));
    }

    public List<ArchiveFormat> formats() {
        return new ArrayList<>(factories.keySet());
    }
}
