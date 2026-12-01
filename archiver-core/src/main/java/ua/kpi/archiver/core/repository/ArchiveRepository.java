package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.Archive;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** Метадані архівів і список нещодавно відкритих. */
public interface ArchiveRepository {

    /** Вставляє архів або оновлює наявний з тим самим шляхом; встановлює {@code id}. */
    Archive save(Archive archive);

    Optional<Archive> findById(long id);

    Optional<Archive> findByPath(Path path);

    /** Нещодавно відкриті архіви, найновіші першими. */
    List<Archive> findRecent(int limit);

    void markOpened(long id, LocalDateTime openedAt);

    /** Видаляє архів разом з усіма пов'язаними записами (томи, журнал, перевірки). */
    void delete(long id);
}
