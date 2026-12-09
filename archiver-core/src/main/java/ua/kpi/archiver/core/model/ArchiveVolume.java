package ua.kpi.archiver.core.model;

import java.nio.file.Path;

public record ArchiveVolume(Long id, long archiveId, int number, Path path, long size, String checksum) {
}
