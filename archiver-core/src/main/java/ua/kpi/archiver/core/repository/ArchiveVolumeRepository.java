package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.ArchiveVolume;

import java.util.List;

public interface ArchiveVolumeRepository {

    List<ArchiveVolume> replaceAll(long archiveId, List<ArchiveVolume> volumes);

    List<ArchiveVolume> findByArchive(long archiveId);
}
