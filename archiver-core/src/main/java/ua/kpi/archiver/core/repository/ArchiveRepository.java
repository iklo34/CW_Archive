package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.Archive;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ArchiveRepository {

    Archive save(Archive archive);

    Optional<Archive> findById(long id);

    Optional<Archive> findByPath(Path path);

    List<Archive> findRecent(int limit);

    void markOpened(long id, LocalDateTime openedAt);

    void delete(long id);
}
