package ua.kpi.archiver.p2p.server;

import ua.kpi.archiver.core.model.RemoteArchive;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public interface SharedArchiveSource {

    List<RemoteArchive> list();

    Optional<Path> pathOf(long id);
}
