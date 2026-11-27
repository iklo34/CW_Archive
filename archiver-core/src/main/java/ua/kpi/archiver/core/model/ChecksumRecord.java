package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;

/**
 * Обчислена контрольна сума архіву.
 *
 * @param valid {@code null}, якщо еталон не задавався; інакше результат порівняння з еталоном
 */
public record ChecksumRecord(Long id, long archiveId, ChecksumAlgorithm algorithm, String value,
                             LocalDateTime calculatedAt, Boolean valid) {
}
