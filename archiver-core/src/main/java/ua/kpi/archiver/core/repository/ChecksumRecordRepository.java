package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.ChecksumRecord;

import java.util.List;

public interface ChecksumRecordRepository {

    ChecksumRecord save(ChecksumRecord record);

    List<ChecksumRecord> findByArchive(long archiveId);
}
