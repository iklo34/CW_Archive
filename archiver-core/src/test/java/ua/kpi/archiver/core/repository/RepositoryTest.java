package ua.kpi.archiver.core.repository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.model.*;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RepositoryTest {

    @TempDir
    Path tmp;

    private Database db;
    private ArchiveRepository archives;
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 1, 12, 0, 30);

    @BeforeEach
    void setUp() {
        db = Database.open(tmp.resolve("data/archiver.db"));
        archives = new JdbcArchiveRepository(db);
    }

    private Archive archive(String name) {
        Archive a = new Archive(tmp.resolve(name), ArchiveFormat.ZIP);
        a.setSize(1234);
        a.setCompressionLevel(6);
        a.setComment("коментар");
        a.setCreatedAt(now);
        a.setModifiedAt(now);
        return archives.save(a);
    }

    @Test
    void migrationIsIdempotent() {
        db.migrate();
        Database.open(tmp.resolve("data/archiver.db"));
        assertEquals(List.of(), archives.findRecent(10));
    }

    @Test
    void archiveSaveUpdatesByPathAndTracksRecent() {
        Archive a = archive("a.zip");
        Archive b = archive("b.zip");
        assertNotNull(a.getId());

        a.setSize(999);
        archives.save(a);
        Archive loaded = archives.findByPath(tmp.resolve("a.zip")).orElseThrow();
        assertEquals(a.getId(), loaded.getId());
        assertEquals(999, loaded.getSize());
        assertEquals("коментар", loaded.getComment());
        assertEquals(now, loaded.getCreatedAt());

        archives.markOpened(a.getId(), now);
        archives.markOpened(b.getId(), now.plusMinutes(1));
        assertEquals(List.of("b.zip", "a.zip"), archives.findRecent(10).stream().map(Archive::getName).toList());
    }

    @Test
    void deletingArchiveCascadesToRelatedRecords() {
        Archive a = archive("a.zip");
        long id = a.getId();
        new JdbcArchiveVolumeRepository(db).replaceAll(id,
                List.of(new ArchiveVolume(null, id, 1, tmp.resolve("a.z01"), 10, "abc")));
        new JdbcChecksumRecordRepository(db).save(
                new ChecksumRecord(null, id, ChecksumAlgorithm.SHA256, "ff", now, true));
        new JdbcTestResultRepository(db).save(new TestResult(null, id, now, TestStatus.OK, 0, "ok"));
        new JdbcOperationLogRepository(db).save(
                new OperationLog(null, id, OperationType.OPEN, now, now, OperationStatus.SUCCESS, null));

        archives.delete(id);

        assertTrue(new JdbcArchiveVolumeRepository(db).findByArchive(id).isEmpty());
        assertTrue(new JdbcChecksumRecordRepository(db).findByArchive(id).isEmpty());
        assertTrue(new JdbcTestResultRepository(db).findByArchive(id).isEmpty());
        assertTrue(new JdbcOperationLogRepository(db).findByArchive(id).isEmpty());
    }

    @Test
    void foreignKeysAreEnforced() {
        assertThrows(DataAccessException.class, () -> new JdbcTestResultRepository(db)
                .save(new TestResult(null, 424242, now, TestStatus.OK, 0, null)));
    }

    @Test
    void volumesChecksumsAndTests() {
        long id = archive("a.zip").getId();
        ArchiveVolumeRepository volumes = new JdbcArchiveVolumeRepository(db);
        volumes.replaceAll(id, List.of(new ArchiveVolume(null, id, 1, tmp.resolve("1"), 1, "x")));
        volumes.replaceAll(id, List.of(
                new ArchiveVolume(null, id, 2, tmp.resolve("a.zip"), 20, "b"),
                new ArchiveVolume(null, id, 1, tmp.resolve("a.z01"), 10, "a")));
        assertEquals(List.of(1, 2), volumes.findByArchive(id).stream().map(ArchiveVolume::number).toList());

        ChecksumRecordRepository checksums = new JdbcChecksumRecordRepository(db);
        checksums.save(new ChecksumRecord(null, id, ChecksumAlgorithm.CRC32, "1", now, null));
        checksums.save(new ChecksumRecord(null, id, ChecksumAlgorithm.MD5, "2", now.plusSeconds(1), false));
        List<ChecksumRecord> records = checksums.findByArchive(id);
        assertEquals(ChecksumAlgorithm.MD5, records.getFirst().algorithm());
        assertEquals(Boolean.FALSE, records.getFirst().valid());
        assertNull(records.get(1).valid());

        TestResult saved = new JdbcTestResultRepository(db).save(
                new TestResult(null, id, now, TestStatus.DAMAGED, 2, "a — CRC"));
        assertEquals(saved, new JdbcTestResultRepository(db).findByArchive(id).getFirst());
    }

    @Test
    void operationLogLifecycle() {
        OperationLogRepository logs = new JdbcOperationLogRepository(db);
        OperationLog started = logs.save(new OperationLog(null, null, OperationType.CREATE, now, null,
                OperationStatus.IN_PROGRESS, null));
        long archiveId = archive("a.zip").getId();
        logs.save(new OperationLog(started.id(), archiveId, OperationType.CREATE, now, now.plusSeconds(5),
                OperationStatus.SUCCESS, "створено"));

        OperationLog loaded = logs.findRecent(1).getFirst();
        assertEquals(OperationStatus.SUCCESS, loaded.status());
        assertEquals(archiveId, loaded.archiveId());
        assertEquals(now.plusSeconds(5), loaded.finishedAt());
    }

    @Test
    void peersSharingAndTransfers() {
        PeerRepository peers = new JdbcPeerRepository(db);
        UUID peerId = UUID.randomUUID();
        peers.save(new Peer(peerId, "ПК-1", "192.168.0.5", 45455, now, true));
        peers.save(new Peer(peerId, "ПК-1 (перейменовано)", "192.168.0.6", 45455, now.plusSeconds(5), true));
        assertEquals("192.168.0.6", peers.findById(peerId).orElseThrow().ipAddress());
        assertEquals(1, peers.markOfflineSeenBefore(now.plusSeconds(40)));
        assertFalse(peers.findAll().getFirst().online());

        long archiveId = archive("a.zip").getId();
        SharedArchiveRepository shared = new JdbcSharedArchiveRepository(db);
        shared.share(archiveId, "aa");
        assertEquals(1, shared.findActive().size());
        shared.unshare(archiveId);
        assertTrue(shared.findActive().isEmpty());
        assertEquals("bb", shared.share(archiveId, "bb").sha256());

        TransferSessionRepository transfers = new JdbcTransferSessionRepository(db);
        TransferSession s = transfers.save(new TransferSession(null, archiveId, peerId, Direction.DOWNLOAD, now, 0,
                OperationStatus.IN_PROGRESS));
        transfers.save(s.withProgress(1000, OperationStatus.SUCCESS));
        TransferSession loaded = transfers.findByArchive(archiveId).getFirst();
        assertEquals(1000, loaded.bytesTransferred());
        assertEquals(OperationStatus.SUCCESS, loaded.status());
    }

    @Test
    void settings() {
        SettingsRepository settings = new JdbcSettingsRepository(db);
        settings.put("tcp.port", "45455");
        settings.put("tcp.port", "50000");
        settings.put("rar.path", "C:/WinRAR/rar.exe");
        assertEquals("50000", settings.get("tcp.port").orElseThrow());
        assertEquals(2, settings.getAll().size());
        settings.put("rar.path", null);
        assertTrue(settings.get("rar.path").isEmpty());
    }
}
