package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.TransferSession;

import java.util.List;

public interface TransferSessionRepository {

    TransferSession save(TransferSession session);

    List<TransferSession> findByArchive(long archiveId);

    List<TransferSession> findRecent(int limit);
}
