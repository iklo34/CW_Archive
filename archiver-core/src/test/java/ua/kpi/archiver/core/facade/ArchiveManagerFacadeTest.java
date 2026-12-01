package ua.kpi.archiver.core.facade;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.adapter.ToolPaths;
import ua.kpi.archiver.core.checksum.Sha256Strategy;
import ua.kpi.archiver.core.format.MetadataChange;
import ua.kpi.archiver.core.model.*;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.repository.Database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.*;

class ArchiveManagerFacadeTest {

    @TempDir
    Path tmp;

    private ArchiveManagerFacade facade;
    private Path src;

    @BeforeEach
    void setUp() throws IOException {
        facade = new ArchiveManagerFacade(Database.open(tmp.resolve("db/archiver.db")));
        src = Files.createDirectories(tmp.resolve("src/project"));
        Files.writeString(src.resolve("a.txt"), "a".repeat(10_000));
        Files.createDirectories(src.resolve("lib"));
        Files.writeString(src.resolve("lib/b.txt"), "bbb");
    }

    private Archive createZip(String name) throws IOException {
        return facade.createArchive(tmp.resolve(name), ArchiveFormat.ZIP, List.of(src), new CreateOptions(7, "коментар"),
                ProgressListener.NONE, CancellationToken.NONE);
    }

    @Test
    void createRegistersArchiveChecksumAndLog() throws IOException {
        Archive archive = createZip("p.zip");

        assertNotNull(archive.getId());
        assertEquals(List.of(archive.getId()), facade.recentArchives().stream().map(Archive::getId).toList());
        ChecksumRecord sha = facade.checksumHistory(archive).getFirst();
        assertEquals(ChecksumAlgorithm.SHA256, sha.algorithm());
        assertEquals(new Sha256Strategy().compute(archive.getPath()), sha.value());

        OperationLog log = facade.history(1).getFirst();
        assertEquals(OperationType.CREATE, log.type());
        assertEquals(OperationStatus.SUCCESS, log.status());
        assertEquals(archive.getId(), log.archiveId());
        assertNotNull(log.finishedAt());
    }

    @Test
    void openKeepsIdAndStoredCompressionLevel() throws IOException {
        Archive created = createZip("p.zip");
        Archive opened = facade.open(created.getPath());
        assertEquals(created.getId(), opened.getId());
        assertEquals(7, opened.getCompressionLevel());
        assertEquals("коментар", opened.getComment());
        assertTrue(opened.getRoot().find("project/lib/b.txt").isPresent());
        assertEquals(OperationType.OPEN, facade.history(1).getFirst().type());
    }

    @Test
    void modifyTestChecksumAndStatistics() throws IOException {
        Archive archive = createZip("p.zip");
        Path extra = Files.writeString(tmp.resolve("new.txt"), "new");
        facade.addEntries(archive, List.of(extra), "project", ProgressListener.NONE, CancellationToken.NONE);
        facade.deleteEntries(archive, List.of("project/lib"), ProgressListener.NONE, CancellationToken.NONE);
        facade.editMetadata(archive, MetadataChange.comment("інший"), CancellationToken.NONE);

        assertEquals(2, facade.statistics(archive).getFileCount());
        assertTrue(facade.entryChecksumManifest(archive).contains("project/new.txt"));
        assertEquals("інший", facade.open(archive.getPath()).getComment());

        TestResult test = facade.test(archive, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(TestStatus.OK, test.status());
        assertNotNull(test.id());

        String md5 = facade.computeChecksum(archive, ChecksumAlgorithm.MD5, null,
                ProgressListener.NONE, CancellationToken.NONE).value();
        ChecksumRecord verified = facade.computeChecksum(archive, ChecksumAlgorithm.MD5, md5.toUpperCase(),
                ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(Boolean.TRUE, verified.valid());
        assertEquals(Boolean.FALSE, facade.computeChecksum(archive, ChecksumAlgorithm.MD5, "00",
                ProgressListener.NONE, CancellationToken.NONE).valid());
    }

    @Test
    void failuresAndCancellationsAreLogged() throws IOException {
        assertThrows(NoSuchFileException.class, () -> facade.createArchive(tmp.resolve("x.zip"), ArchiveFormat.ZIP,
                List.of(tmp.resolve("missing")), CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE));
        OperationLog failed = facade.history(1).getFirst();
        assertEquals(OperationStatus.FAILED, failed.status());
        assertTrue(failed.details().startsWith("Файл не знайдено"), failed.details());

        Archive archive = createZip("p.zip");
        CancellationToken token = new CancellationToken();
        token.cancel();
        assertThrows(CancellationException.class, () -> facade.extract(archive, List.of(), tmp.resolve("out"),
                ProgressListener.NONE, token));
        assertEquals(OperationStatus.CANCELLED, facade.history(1).getFirst().status());
    }

    @Test
    void splitMergeAndVolumes() throws IOException {
        Path big = src.resolve("big.bin");
        byte[] data = new byte[200_000];
        new java.util.Random(3).nextBytes(data);
        Files.write(big, data);
        Archive archive = facade.createArchive(tmp.resolve("p.tar.gz"), ArchiveFormat.TAR_GZ, List.of(src),
                CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE);

        List<ArchiveVolume> parts = facade.split(archive, 64 * 1024, tmp.resolve("parts"),
                ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(parts, facade.volumes(archive));
        assertTrue(parts.getFirst().id() != null && parts.size() >= 3);

        Archive merged = facade.merge(parts.getFirst().path(), tmp.resolve("merged.tar.gz"),
                ProgressListener.NONE, CancellationToken.NONE);
        assertTrue(merged.getRoot().find("project/big.bin").isPresent());
    }

    @Test
    void sharingAndSettings() throws IOException {
        Archive archive = createZip("p.zip");
        assertFalse(facade.isShared(archive));
        SharedArchive s = facade.share(archive);
        assertEquals(new Sha256Strategy().compute(archive.getPath()), s.sha256());
        assertTrue(facade.isShared(archive));
        assertEquals(archive.getId(), facade.sharedArchives().getFirst().archive().getId());
        facade.unshare(archive);
        assertTrue(facade.sharedArchives().isEmpty());

        AppSettings settings = facade.getSettings();
        assertEquals(AppSettings.DEFAULT_TCP_PORT, settings.getTcpPort());
        settings.setTcpPort(50000);
        assertEquals(50000, settings.getTcpPort());
        assertEquals(settings.getPeerId(), settings.getPeerId(), "ідентифікатор вузла постійний");
        assertThrows(IllegalArgumentException.class, () -> settings.setUdpPort(80));

        settings.setToolPaths(new ToolPaths(null, null, null, null));
        facade.reloadTools();
        assertTrue(facade.capabilities(ArchiveFormat.ZIP).create());
    }
}
