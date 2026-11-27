package ua.kpi.archiver.core.adapter;

import ua.kpi.archiver.core.model.ArchiveEntry;

import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;

/** Допоміжні перетворення, спільні для адаптерів. */
final class EntrySupport {

    private EntrySupport() {
    }

    /** Чи потрапляє запис у вибірку: збіг шляху або вкладеність у вибрану папку; порожня вибірка — усе. */
    static boolean isSelected(Collection<String> selection, String entryPath) {
        if (selection.isEmpty()) {
            return true;
        }
        String path = ArchiveEntry.normalize(entryPath);
        for (String selected : selection) {
            String s = ArchiveEntry.normalize(selected);
            if (path.equals(s) || path.startsWith(s + "/")) {
                return true;
            }
        }
        return false;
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
