package ua.kpi.archiver.core.service;

import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Мережа очима ядра. Реалізацію підставляє модуль p2p, тому ядро від нього не залежить. */
public interface PeerTransport {

    List<RemoteArchive> list(Peer peer) throws IOException;

    void download(Peer peer, RemoteArchive archive, Path partFile, ProgressListener listener,
                  CancellationToken token) throws IOException;
}
