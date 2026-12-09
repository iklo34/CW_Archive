package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.OperationLog;

import java.util.List;

public interface OperationLogRepository {

    OperationLog save(OperationLog log);

    List<OperationLog> findRecent(int limit);

    List<OperationLog> findByArchive(long archiveId);
}
