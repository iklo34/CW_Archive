package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;

public record OperationLog(Long id, Long archiveId, OperationType type, LocalDateTime startedAt,
                           LocalDateTime finishedAt, OperationStatus status, String details) {
}
