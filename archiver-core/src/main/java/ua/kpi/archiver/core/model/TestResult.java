package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;

public record TestResult(Long id, long archiveId, LocalDateTime testedAt, TestStatus status,
                         int damagedEntries, String message) {
}
