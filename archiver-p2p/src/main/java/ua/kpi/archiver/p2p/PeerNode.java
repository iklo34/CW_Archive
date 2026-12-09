package ua.kpi.archiver.p2p;

import ua.kpi.archiver.core.service.AppSettings;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;
import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.p2p.client.PeerClient;
import ua.kpi.archiver.p2p.discovery.DiscoveryService;
import ua.kpi.archiver.p2p.protocol.Protocol.Hello;
import ua.kpi.archiver.p2p.server.PeerServer;
import ua.kpi.archiver.p2p.server.SharedArchiveSource;

import java.io.Closeable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Вузол P2P-мережі: одночасно сервер (віддає спільні архіви) і клієнт (завантажує чужі),
 * плюс служба виявлення. Підключає клієнт до фасаду як {@link ua.kpi.archiver.core.service.PeerTransport}.
 */
public final class PeerNode implements Closeable {

    private static final Logger LOG = Logger.getLogger(PeerNode.class.getName());

    private final ArchiveManagerFacade facade;
    private final PeerServer server;
    private final DiscoveryService discovery;

    private PeerNode(ArchiveManagerFacade facade, PeerServer server, DiscoveryService discovery) {
        this.facade = facade;
        this.server = server;
        this.discovery = discovery;
    }

    /** Запускає вузол з портами й ім'ям із налаштувань. */
    public static PeerNode start(ArchiveManagerFacade facade, DiscoveryService.Listener listener) throws IOException {
        AppSettings settings = facade.getSettings();
        int udpPort = settings.getUdpPort();
        return start(facade, settings.getTcpPort(), udpPort,
                (self) -> DiscoveryService.forLan(self, udpPort, saving(facade, listener)));
    }

    /** Варіант для тестів: власна служба виявлення. */
    static PeerNode start(ArchiveManagerFacade facade, int tcpPort, int udpPort,
                          java.util.function.Function<Hello, DiscoveryService> discoveryFactory) throws IOException {
        PeerServer server = new PeerServer(tcpPort, sharedSource(facade));
        DiscoveryService discovery;
        try {
            AppSettings settings = facade.getSettings();
            discovery = discoveryFactory.apply(new Hello(settings.getPeerId(), server.getPort(), settings.getPeerName()));
            discovery.start();
        } catch (IOException | RuntimeException e) {
            server.close();
            throw e;
        }
        facade.setTransport(new PeerClient());
        return new PeerNode(facade, server, discovery);
    }

    /** Зберігає знайдені вузли в БД (для журналу передач) і передає список далі. */
    private static DiscoveryService.Listener saving(ArchiveManagerFacade facade, DiscoveryService.Listener next) {
        return peers -> {
            for (Peer peer : peers) {
                try {
                    facade.savePeer(peer);
                } catch (RuntimeException e) {
                    LOG.log(Level.WARNING, "Не вдалося зберегти вузол " + peer.name(), e);
                }
            }
            next.peersChanged(peers);
        };
    }

    /** Спільні архіви фасаду в тому вигляді, в якому їх бачать інші вузли. */
    static SharedArchiveSource sharedSource(ArchiveManagerFacade facade) {
        return new SharedArchiveSource() {
            @Override
            public List<RemoteArchive> list() {
                List<RemoteArchive> result = new ArrayList<>();
                for (ArchiveManagerFacade.SharedEntry entry : facade.sharedArchives()) {
                    Path path = entry.archive().getPath();
                    try {
                        result.add(new RemoteArchive(entry.archive().getId(), path.getFileName().toString(),
                                Files.size(path), entry.shared().sha256()));
                    } catch (IOException e) {
                        LOG.log(Level.FINE, "Спільний архів недоступний: " + path, e);
                    }
                }
                return result;
            }

            @Override
            public Optional<Path> pathOf(long id) {
                return facade.findShared(id).map(e -> e.archive().getPath());
            }
        };
    }

    public List<Peer> peers() {
        return discovery.peers();
    }

    public int tcpPort() {
        return server.getPort();
    }

    public int udpPort() {
        return discovery.getPort();
    }

    @Override
    public void close() {
        facade.setTransport(null);
        discovery.close();
        try {
            server.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
