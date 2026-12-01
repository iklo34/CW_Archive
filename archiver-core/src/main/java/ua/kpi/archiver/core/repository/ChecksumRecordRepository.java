package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.ChecksumRecord;

import java.util.List;

/** Обчислені контрольні суми архівів. */
public interface ChecksumRecordRepository {

    ChecksumRecord save(ChecksumRecord record);

    /** Записи архіву, найновіші першими. */
    List<ChecksumRecord> findByArchive(long archiveId);
}
