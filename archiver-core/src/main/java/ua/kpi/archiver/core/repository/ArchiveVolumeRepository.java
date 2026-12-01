package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.ArchiveVolume;

import java.util.List;

/** Томи (частини) архівів. */
public interface ArchiveVolumeRepository {

    /** Замінює томи архіву новим набором. */
    List<ArchiveVolume> replaceAll(long archiveId, List<ArchiveVolume> volumes);

    List<ArchiveVolume> findByArchive(long archiveId);
}
