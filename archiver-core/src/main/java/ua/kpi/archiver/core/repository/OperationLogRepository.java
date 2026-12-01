package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.OperationLog;

import java.util.List;

/** Журнал операцій. */
public interface OperationLogRepository {

    /** Вставляє новий запис або оновлює наявний за {@code id} (завершення операції). */
    OperationLog save(OperationLog log);

    /** Останні записи журналу, найновіші першими. */
    List<OperationLog> findRecent(int limit);

    List<OperationLog> findByArchive(long archiveId);
}
