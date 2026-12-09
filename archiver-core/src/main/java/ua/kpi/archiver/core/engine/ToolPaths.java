package ua.kpi.archiver.core.engine;

import java.nio.file.Path;
import java.util.List;

public record ToolPaths(Path rar, Path unrar, Path unace, Path ace) {

    public static ToolPaths detect() {
        List<Path> dirs = ExecutableLocator.winRarDirs();
        return new ToolPaths(
                ExecutableLocator.find("rar", dirs).orElse(null),
                ExecutableLocator.find("unrar", dirs).orElse(null),
                ExecutableLocator.find("unace", dirs).orElse(null),
                ExecutableLocator.find("ace32", dirs).or(() -> ExecutableLocator.find("ace", dirs)).orElse(null));
    }

    public ToolPaths orElse(ToolPaths fallback) {
        return new ToolPaths(
                rar != null ? rar : fallback.rar,
                unrar != null ? unrar : fallback.unrar,
                unace != null ? unace : fallback.unace,
                ace != null ? ace : fallback.ace);
    }
}
