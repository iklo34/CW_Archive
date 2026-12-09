package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;

public record SharedArchive(Long id, long archiveId, LocalDateTime sharedAt, String sha256, boolean active) {
}
