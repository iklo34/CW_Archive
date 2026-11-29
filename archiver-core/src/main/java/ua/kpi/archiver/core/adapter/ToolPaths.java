package ua.kpi.archiver.core.adapter;

import java.nio.file.Path;
import java.util.List;

/**
 * Шляхи до зовнішніх утиліт; {@code null} означає, що утиліта недоступна.
 * Значення з налаштувань мають пріоритет над автоматично знайденими.
 */
public record ToolPaths(Path rar, Path unrar, Path unace, Path ace) {

    /** Шукає утиліти в PATH і типових папках. */
    public static ToolPaths detect() {
        List<Path> dirs = ExecutableLocator.winRarDirs();
        return new ToolPaths(
                ExecutableLocator.find("rar", dirs).orElse(null),
                ExecutableLocator.find("unrar", dirs).orElse(null),
                ExecutableLocator.find("unace", dirs).orElse(null),
                ExecutableLocator.find("ace32", dirs).or(() -> ExecutableLocator.find("ace", dirs)).orElse(null));
    }

    /** Заповнює порожні шляхи цього набору значеннями з {@code fallback}. */
    public ToolPaths orElse(ToolPaths fallback) {
        return new ToolPaths(
                rar != null ? rar : fallback.rar,
                unrar != null ? unrar : fallback.unrar,
                unace != null ? unace : fallback.unace,
                ace != null ? ace : fallback.ace);
    }
}
