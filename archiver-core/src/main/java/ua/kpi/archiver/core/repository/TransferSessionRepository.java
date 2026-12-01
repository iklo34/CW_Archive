package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.TransferSession;

import java.util.List;

/** Сеанси передачі архівів між вузлами. */
public interface TransferSessionRepository {

    /** Вставляє новий сеанс або оновлює прогрес і стан наявного. */
    TransferSession save(TransferSession session);

    List<TransferSession> findByArchive(long archiveId);

    List<TransferSession> findRecent(int limit);
}
