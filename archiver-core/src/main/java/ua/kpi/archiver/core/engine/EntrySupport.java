package ua.kpi.archiver.core.engine;

import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.security.PathSanitizer;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

final class EntrySupport {

    private EntrySupport() {
    }

    static boolean isSelected(Collection<String> selection, String entryPath) {
        return ArchiveEntry.isSelected(selection, entryPath);
    }

    static int parsePosix(String attributes) {
        String symbols = "rwxrwxrwx";
        int mode = 0;
        for (int i = 0; i < 9; i++) {
            if (attributes.charAt(i) == symbols.charAt(i)) {
                mode |= 1 << (8 - i);
            }
        }
        return mode;
    }

    static void checkSafeToExtract(FolderEntry root, Collection<String> selection, Path destination)
            throws IOException {
        for (ArchiveEntry child : root.getChildren()) {
            if (isSelected(selection, child.getRelativePath())) {
                PathSanitizer.resolve(destination, child.getRelativePath());
            }
            if (child instanceof FolderEntry folder) {
                checkSafeToExtract(folder, selection, destination);
            }
        }
    }

    static List<String> cliPatterns(Collection<String> entries) {
        List<String> result = new ArrayList<>();
        for (String entry : entries) {
            String name = toNative(ArchiveEntry.normalize(entry));
            result.add(name);
            result.add(name + File.separator + "*");
        }
        return result;
    }

    static String toNative(String path) {
        return path.replace('/', File.separatorChar);
    }

    static void deleteRecursively(Path dir) {
        try (java.util.stream.Stream<Path> walk = java.nio.file.Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    java.nio.file.Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    static String baseName(Path file, String extension) {
        String name = file.getFileName().toString();
        return name.toLowerCase(java.util.Locale.ROOT).endsWith(extension)
                ? name.substring(0, name.length() - extension.length()) : name;
    }

    static FileTime toFileTime(LocalDateTime time) {
        return FileTime.from(time.atZone(ZoneId.systemDefault()).toInstant());
    }

    static LocalDateTime toLocal(FileTime time) {
        return time == null ? null : LocalDateTime.ofInstant(time.toInstant(), ZoneId.systemDefault());
    }

    static String posixString(int mode) {
        int perms = mode & 0777;
        if (perms == 0) {
            return null;
        }
        String symbols = "rwxrwxrwx";
        StringBuilder sb = new StringBuilder(9);
        for (int i = 0; i < 9; i++) {
            sb.append((perms & (1 << (8 - i))) != 0 ? symbols.charAt(i) : '-');
        }
        return sb.toString();
    }
}
