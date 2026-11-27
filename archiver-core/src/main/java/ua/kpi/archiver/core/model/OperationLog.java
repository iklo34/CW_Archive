package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;

/**
 * Запис журналу операцій.
 *
 * @param archiveId {@code null} для операцій, не пов'язаних з конкретним архівом
 * @param finishedAt {@code null}, поки операція виконується
 */
public record OperationLog(Long id, Long archiveId, OperationType type, LocalDateTime startedAt,
                           LocalDateTime finishedAt, OperationStatus status, String details) {
}
