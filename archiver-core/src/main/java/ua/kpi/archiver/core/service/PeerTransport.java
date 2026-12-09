package ua.kpi.archiver.core.service;

import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Мережевий транспорт між вузлами, яким користується фасад. Ядро не залежить від модуля p2p:
 * реалізацію ({@code PeerClient}) передає фасаду мережевий модуль під час запуску.
 */
public interface PeerTransport {

    /** Спільні архіви вузла. */
    List<RemoteArchive> list(Peer peer) throws IOException;

    /**
     * Докачує архів у файл {@code partFile}: якщо файл уже частково завантажено,
     * передача продовжується з його поточного розміру.
     */
    void download(Peer peer, RemoteArchive archive, Path partFile, ProgressListener listener,
                  CancellationToken token) throws IOException;
}
