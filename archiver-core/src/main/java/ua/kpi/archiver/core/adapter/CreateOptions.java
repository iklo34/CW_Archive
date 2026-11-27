package ua.kpi.archiver.core.adapter;

/**
 * Параметри створення архіву.
 *
 * @param compressionLevel рівень стиснення від 0 (без стиснення) до 9 (максимальний)
 * @param comment          коментар архіву або {@code null}; ігнорується форматами без коментарів
 */
public record CreateOptions(int compressionLevel, String comment) {

    public static final int DEFAULT_LEVEL = 6;

    public CreateOptions {
        if (compressionLevel < 0 || compressionLevel > 9) {
            throw new IllegalArgumentException("Рівень стиснення має бути від 0 до 9: " + compressionLevel);
        }
    }

    public static CreateOptions defaults() {
        return new CreateOptions(DEFAULT_LEVEL, null);
    }
}
