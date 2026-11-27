package ua.kpi.archiver.core.model;

import java.time.LocalDateTime;

/** Позначка, що архів наданий у спільний доступ іншим вузлам. */
public record SharedArchive(Long id, long archiveId, LocalDateTime sharedAt, String sha256, boolean active) {
}
