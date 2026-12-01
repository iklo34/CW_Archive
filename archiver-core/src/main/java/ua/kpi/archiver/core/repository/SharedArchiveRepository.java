package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.SharedArchive;

import java.util.List;
import java.util.Optional;

/** Архіви, надані у спільний доступ. */
public interface SharedArchiveRepository {

    /** Відкриває доступ до архіву (або оновлює SHA-256 повторно наданого). */
    SharedArchive share(long archiveId, String sha256);

    /** Закриває доступ, зберігаючи історію. */
    void unshare(long archiveId);

    Optional<SharedArchive> findByArchive(long archiveId);

    List<SharedArchive> findActive();
}
