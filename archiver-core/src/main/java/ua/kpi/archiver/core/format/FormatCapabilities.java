package ua.kpi.archiver.core.format;

/**
 * Які операції підтримує формат з урахуванням доступних утиліт.
 * UI вимикає команди, для яких відповідний прапорець хибний.
 */
public record FormatCapabilities(
        boolean create,
        boolean modify,
        boolean extract,
        boolean test,
        boolean editComment,
        boolean editDates,
        boolean split) {

    /** Формат доступний лише для читання (перегляд, розпакування, тестування). */
    public static FormatCapabilities readOnly() {
        return new FormatCapabilities(false, false, true, true, false, false, false);
    }

    /** Формат недоступний зовсім (немає потрібної утиліти). */
    public static FormatCapabilities unavailable() {
        return new FormatCapabilities(false, false, false, false, false, false, false);
    }
}
