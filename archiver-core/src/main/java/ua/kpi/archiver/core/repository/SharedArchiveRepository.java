package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.SharedArchive;

import java.util.List;
import java.util.Optional;

public interface SharedArchiveRepository {

    SharedArchive share(long archiveId, String sha256);

    void unshare(long archiveId);

    Optional<SharedArchive> findByArchive(long archiveId);

    List<SharedArchive> findActive();
}
