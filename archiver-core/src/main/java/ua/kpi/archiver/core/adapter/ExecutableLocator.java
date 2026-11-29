package ua.kpi.archiver.core.adapter;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Пошук консольних утиліт у PATH і типових папках встановлення. */
public final class ExecutableLocator {

    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private ExecutableLocator() {
    }

    /**
     * @param name       ім'я без розширення, наприклад {@code rar}
     * @param extraDirs  додаткові папки, які перевіряються після PATH
     */
    public static Optional<Path> find(String name, List<Path> extraDirs) {
        String fileName = WINDOWS ? name + ".exe" : name;
        List<Path> dirs = new ArrayList<>();
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(File.pathSeparator)) {
                if (!dir.isBlank()) {
                    dirs.add(Path.of(dir.strip()));
                }
            }
        }
        dirs.addAll(extraDirs);
        for (Path dir : dirs) {
            Path candidate = dir.resolve(fileName);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /** Типові папки WinRAR. */
    public static List<Path> winRarDirs() {
        if (!WINDOWS) {
            return List.of(Path.of("/usr/bin"), Path.of("/usr/local/bin"));
        }
        List<Path> dirs = new ArrayList<>();
        for (String env : List.of("ProgramFiles", "ProgramFiles(x86)", "ProgramW6432")) {
            String base = System.getenv(env);
            if (base != null) {
                dirs.add(Path.of(base, "WinRAR"));
            }
        }
        return dirs;
    }
}
