package ua.kpi.archiver.p2p.server;

import ua.kpi.archiver.core.model.RemoteArchive;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/** Звідки сервер бере перелік спільних архівів. Доступні лише явно позначені архіви. */
public interface SharedArchiveSource {

    List<RemoteArchive> list();

    /** Файл спільного архіву або порожньо, якщо архів не надано в доступ. */
    Optional<Path> pathOf(long id);
}
