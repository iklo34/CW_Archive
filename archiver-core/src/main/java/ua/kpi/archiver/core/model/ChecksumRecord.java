package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;

public record ChecksumRecord(Long id, long archiveId, ChecksumAlgorithm algorithm, String value,
                             LocalDateTime calculatedAt, Boolean valid) {
}
