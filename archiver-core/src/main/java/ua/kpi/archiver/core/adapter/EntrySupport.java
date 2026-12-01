package ua.kpi.archiver.core.adapter;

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

/** Допоміжні перетворення, спільні для адаптерів. */
final class EntrySupport {

    private EntrySupport() {
    }

    /** Чи потрапляє запис у вибірку: збіг шляху або вкладеність у вибрану папку; порожня вибірка — усе. */
    static boolean isSelected(Collection<String> selection, String entryPath) {
        return ArchiveEntry.isSelected(selection, entryPath);
    }

    /** Розбирає права у вигляді {@code rwxr-xr-x} у числовий режим Unix. */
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

    /**
     * Перевіряє імена вибраних записів на Zip Slip до запуску зовнішньої утиліти.
     *
     * @throws IOException якщо хоча б один запис вийшов би за межі {@code destination}
     */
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

    /** Аргументи для консольних утиліт: ім'я запису та маска його вмісту, щоб папки оброблялися цілком. */
    static List<String> cliPatterns(Collection<String> entries) {
        List<String> result = new ArrayList<>();
        for (String entry : entries) {
            String name = toNative(ArchiveEntry.normalize(entry));
            result.add(name);
            result.add(name + File.separator + "*");
        }
        return result;
    }

    /** Шлях запису з роздільником поточної ОС, як його очікують утиліти. */
    static String toNative(String path) {
        return path.replace('/', File.separatorChar);
    }

    /** Видаляє тимчасову папку з усім вмістом; помилки ігноруються. */
    static void deleteRecursively(Path dir) {
        try (java.util.stream.Stream<Path> walk = java.nio.file.Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    java.nio.file.Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // тимчасовий файл лишиться — некритично
                }
            });
        } catch (IOException ignored) {
            // папки вже немає
        }
    }

    /** Ім'я файлу без розширення формату, наприклад {@code a.tar.gz} → {@code a}. */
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

    /** Права доступу Unix у вигляді {@code rwxr-xr-x}; {@code null}, якщо їх немає. */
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
