package ua.kpi.archiver.ui;

import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.split.VolumeSplitter;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Розмір частини архіву, введений текстом: «100 МБ», «1,5 ГБ», «64 КБ». */
public final class PartSize {

    /** Готові варіанти зі сценарію розбиття. */
    public static final List<String> PRESETS = List.of("100 МБ", "700 МБ", "4 ГБ");

    private static final Pattern SIZE = Pattern.compile("(\\d{1,9}(?:[.,]\\d{1,3})?)\\s*(Б|КБ|МБ|ГБ|B|KB|MB|GB)");

    private PartSize() {
    }

    /** Розмір у байтах або -1, якщо текст некоректний. */
    public static long parse(String text) {
        Matcher m = SIZE.matcher(text == null ? "" : text.strip().toUpperCase(Locale.ROOT));
        if (!m.matches()) {
            return -1;
        }
        long unit = switch (m.group(2)) {
            case "КБ", "KB" -> 1L << 10;
            case "МБ", "MB" -> 1L << 20;
            case "ГБ", "GB" -> 1L << 30;
            default -> 1L;
        };
        return (long) (Double.parseDouble(m.group(1).replace(',', '.')) * unit);
    }

    /** Розмір для конкретного формату: «4 ГБ» для ZIP — це найбільший дозволений том (4 ГБ без одного байта). */
    public static long parse(String text, ArchiveFormat format) {
        long size = parse(text);
        return format == ArchiveFormat.ZIP && size == VolumeSplitter.MAX_ZIP_PART_SIZE + 1
                ? VolumeSplitter.MAX_ZIP_PART_SIZE : size;
    }

    /** Пояснення, чому розмір не підходить, або {@code null}, якщо він правильний. */
    public static String problem(long size, ArchiveFormat format) {
        if (size < 0) {
            return "Введіть розмір, наприклад «100 МБ»";
        }
        if (size < VolumeSplitter.MIN_PART_SIZE) {
            return "Мінімальний розмір частини — 64 КБ";
        }
        if (format == ArchiveFormat.ZIP && size > VolumeSplitter.MAX_ZIP_PART_SIZE) {
            return "Том ZIP не може перевищувати 4 ГБ";
        }
        return null;
    }
}
