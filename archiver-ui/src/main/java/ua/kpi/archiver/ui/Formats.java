package ua.kpi.archiver.ui;

import ua.kpi.archiver.core.model.FileEntry;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Форматування розмірів, дат і контрольних сум для відображення в інтерфейсі. */
public final class Formats {

    public static final String UNKNOWN = "—";
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");
    private static final String[] UNITS = {"Б", "КБ", "МБ", "ГБ", "ТБ"};

    private Formats() {
    }

    /** Розмір у байтах у зручних одиницях; від'ємне значення означає «невідомо». */
    public static String size(long bytes) {
        if (bytes < 0) {
            return UNKNOWN;
        }
        if (bytes < 1024) {
            return bytes + " " + UNITS[0];
        }
        double value = bytes;
        int unit = 0;
        while (value >= 1024 && unit < UNITS.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(Locale.ROOT, "%.1f %s", value, UNITS[unit]).replace('.', ',');
    }

    public static String dateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME.format(value);
    }

    public static String crc(long crc) {
        return crc == FileEntry.NO_CRC ? "" : String.format("%08X", crc);
    }

    /** Ступінь стиснення у відсотках або «—», якщо стиснутий розмір невідомий. */
    public static String ratio(long size, long compressed) {
        if (size <= 0 || compressed < 0) {
            return UNKNOWN;
        }
        return Math.round(100.0 * compressed / size) + " %";
    }
}
