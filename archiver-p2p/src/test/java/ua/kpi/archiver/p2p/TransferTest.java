package ua.kpi.archiver.p2p;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.engine.CreateOptions;
import ua.kpi.archiver.core.checksum.ChecksumStrategy;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.ChecksumAlgorithm;
import ua.kpi.archiver.core.model.Direction;
import ua.kpi.archiver.core.model.OperationStatus;
import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.core.model.TransferSession;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.repository.Database;
import ua.kpi.archiver.p2p.client.PeerClient;
import ua.kpi.archiver.p2p.discovery.DiscoveryService;
import ua.kpi.archiver.p2p.protocol.Protocol;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ProtocolException;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Передача архівів між двома вузлами через справжні TCP-з'єднання на loopback. */
class TransferTest {

    @TempDir
    Path dir;

    private ArchiveManagerFacade owner;
    private ArchiveManagerFacade receiver;
    private PeerNode ownerNode;
    private Archive shared;
    private Peer ownerPeer;
    private Path downloads;

    @BeforeEach
    void setUp() throws IOException {
        owner = new ArchiveManagerFacade(Database.open(dir.resolve("owner/archiver.db")));
        receiver = new ArchiveManagerFacade(Database.open(dir.resolve("receiver/archiver.db")));
        receiver.setTransport(new PeerClient(3, 50));

        Path src = Files.createDirectories(dir.resolve("src"));
        byte[] data = new byte[700_000];
        new Random(42).nextBytes(data);
        Files.write(src.resolve("random.bin"), data);
        Files.writeString(src.resolve("readme.txt"), "Привіт, вузле!");
        shared = owner.createArchive(dir.resolve("owner/data.zip"), ArchiveFormat.ZIP,
                List.of(src.resolve("random.bin"), src.resolve("readme.txt")), new CreateOptions(0, null),
                ProgressListener.NONE, CancellationToken.NONE);
        owner.share(shared);

        ownerNode = PeerNode.start(owner, 0, 0, self -> new DiscoveryService(self, 0, List::of,
                Duration.ofSeconds(5), Duration.ofSeconds(30), peers -> { }));
        ownerPeer = new Peer(owner.getSettings().getPeerId(), "Власник", "127.0.0.1", ownerNode.tcpPort(),
                LocalDateTime.now(), true);
        downloads = dir.resolve("downloads");
    }

    @AfterEach
    void tearDown() {
        ownerNode.close();
    }

    @Test
    void listsOnlySharedArchivesAndDownloadsWithChecksum() throws Exception {
        List<RemoteArchive> remote = receiver.remoteArchives(ownerPeer);
        assertEquals(1, remote.size());
        RemoteArchive archive = remote.getFirst();
        assertEquals("data.zip", archive.name());
        assertEquals(Files.size(shared.getPath()), archive.size());

        List<Long> progress = new ArrayList<>();
        Archive downloaded = receiver.download(ownerPeer, archive, downloads,
                (done, total) -> progress.add(done), CancellationToken.NONE);

        assertArrayEquals(Files.readAllBytes(shared.getPath()), Files.readAllBytes(downloaded.getPath()));
        assertEquals(2, downloaded.getEntries().size());
        assertEquals(archive.size(), (long) progress.getLast());
        try (var files = Files.list(downloads)) {
            assertEquals(List.of("data.zip"), files.map(p -> p.getFileName().toString()).toList(),
                    "тимчасовий .part-файл прибрано");
        }
        TransferSession session = receiver.transferHistory(10).getFirst();
        assertEquals(Direction.DOWNLOAD, session.direction());
        assertEquals(OperationStatus.SUCCESS, session.status());
        assertEquals(archive.size(), session.bytesTransferred());

        // Повторне завантаження не перезаписує наявний файл.
        Archive second = receiver.download(ownerPeer, archive, downloads, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals("data (1).zip", second.getPath().getFileName().toString());

        owner.unshare(shared);
        assertTrue(receiver.remoteArchives(ownerPeer).isEmpty());
        IOException refused = assertThrows(IOException.class, () ->
                receiver.download(ownerPeer, archive, downloads, ProgressListener.NONE, CancellationToken.NONE));
        assertTrue(refused.getMessage().contains("не надано"), refused.getMessage());
    }

    @Test
    void resumesFromExistingPartFile() throws Exception {
        RemoteArchive archive = receiver.remoteArchives(ownerPeer).getFirst();
        byte[] bytes = Files.readAllBytes(shared.getPath());
        Files.createDirectories(downloads);
        Path part = partFile(archive);
        Files.write(part, Arrays.copyOf(bytes, bytes.length / 2));

        List<Long> progress = new ArrayList<>();
        Archive downloaded = receiver.download(ownerPeer, archive, downloads,
                (done, total) -> progress.add(done), CancellationToken.NONE);

        assertEquals(bytes.length / 2, (long) progress.getFirst(), "передача почалася зі зміщення");
        assertArrayEquals(bytes, Files.readAllBytes(downloaded.getPath()));
    }

    @Test
    void corruptedPartIsDownloadedAgain() throws Exception {
        RemoteArchive archive = receiver.remoteArchives(ownerPeer).getFirst();
        byte[] bytes = Files.readAllBytes(shared.getPath());
        Files.createDirectories(downloads);
        byte[] garbage = new byte[bytes.length / 3];
        Arrays.fill(garbage, (byte) 0x55);
        Files.write(partFile(archive), garbage);

        Archive downloaded = receiver.download(ownerPeer, archive, downloads, ProgressListener.NONE,
                CancellationToken.NONE);
        assertArrayEquals(bytes, Files.readAllBytes(downloaded.getPath()));
    }

    @Test
    void reconnectsAfterDroppedConnection() throws Exception {
        byte[] bytes = Files.readAllBytes(shared.getPath());
        String sha = ChecksumStrategy.of(ChecksumAlgorithm.SHA256).compute(shared.getPath());
        AtomicInteger connections = new AtomicInteger();
        try (ServerSocket flaky = new ServerSocket(0)) {
            Thread.ofVirtual().start(() -> serveFlaky(flaky, bytes, connections));
            Peer peer = new Peer(UUID.randomUUID(), "Нестабільний", "127.0.0.1", flaky.getLocalPort(),
                    LocalDateTime.now(), true);
            Archive downloaded = receiver.download(peer, new RemoteArchive(1, "flaky.zip", bytes.length, sha),
                    downloads, ProgressListener.NONE, CancellationToken.NONE);
            assertArrayEquals(bytes, Files.readAllBytes(downloaded.getPath()));
            assertEquals(2, connections.get(), "друге з'єднання докачало решту");
        }
    }

    @Test
    void cancellationKeepsPartForLaterResume() throws Exception {
        RemoteArchive archive = receiver.remoteArchives(ownerPeer).getFirst();
        CancellationToken token = new CancellationToken();
        assertThrows(CancellationException.class, () -> receiver.download(ownerPeer, archive, downloads,
                (done, total) -> {
                    if (done > 0) {
                        token.cancel();
                    }
                }, token));
        assertTrue(Files.size(partFile(archive)) > 0);
        assertFalse(Files.exists(downloads.resolve("data.zip")));
        assertEquals(OperationStatus.CANCELLED, receiver.transferHistory(1).getFirst().status());

        Archive downloaded = receiver.download(ownerPeer, archive, downloads, ProgressListener.NONE,
                CancellationToken.NONE);
        assertArrayEquals(Files.readAllBytes(shared.getPath()), Files.readAllBytes(downloaded.getPath()));
    }

    @Test
    void unknownArchiveIdIsRefused() {
        RemoteArchive bogus = new RemoteArchive(9999, "x.zip", 10, "0".repeat(64));
        assertThrows(ProtocolException.class, () -> new PeerClient().download(ownerPeer, bogus,
                dir.resolve("x.part"), ProgressListener.NONE, CancellationToken.NONE));
    }

    private Path partFile(RemoteArchive archive) {
        return downloads.resolve(".archiver-" + archive.sha256().substring(0, 16) + "-" + archive.name() + ".part");
    }

    /** Перше з'єднання обривається посередині, друге віддає решту з запитаного зміщення. */
    private static void serveFlaky(ServerSocket server, byte[] bytes, AtomicInteger connections) {
        while (!server.isClosed()) {
            try (Socket socket = server.accept()) {
                int n = connections.incrementAndGet();
                InputStream in = new BufferedInputStream(socket.getInputStream());
                String[] request = Protocol.split(Protocol.readLine(in));
                int offset = Integer.parseInt(request[2]);
                OutputStream out = socket.getOutputStream();
                Protocol.writeLine(out, Protocol.join(Protocol.DATA, Integer.toString(bytes.length - offset)));
                int end = n == 1 ? bytes.length / 2 : bytes.length;
                out.write(bytes, offset, end - offset);
                out.flush();
            } catch (IOException e) {
                return;
            }
        }
    }
}
