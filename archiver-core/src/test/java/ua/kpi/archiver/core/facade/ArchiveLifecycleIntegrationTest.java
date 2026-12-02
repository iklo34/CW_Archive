package ua.kpi.archiver.core.facade;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.ArchiveVolume;
import ua.kpi.archiver.core.model.OperationStatus;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.repository.Database;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Повний життєвий цикл архіву через фасад, а також вимоги до швидкості й збереження даних. */
class ArchiveLifecycleIntegrationTest {

    private static final ProgressListener NO_PROGRESS = ProgressListener.NONE;
    private static final CancellationToken NO_CANCEL = CancellationToken.NONE;

    @TempDir
    Path dir;

    private ArchiveManagerFacade facade;
    private Path source;
    private byte[] data;

    @BeforeEach
    void setUp() throws IOException {
        facade = new ArchiveManagerFacade(Database.open(dir.resolve("db/archiver.db")));
        source = Files.createDirectories(dir.resolve("Документи"));
        data = new byte[300_000];
        new Random(1).nextBytes(data);
        Files.write(source.resolve("дані.bin"), data);
    }

    @ParameterizedTest
    @EnumSource(value = ArchiveFormat.class, names = {"ZIP", "TAR_GZ", "RAR"})
    void fullCycle(ArchiveFormat format) throws IOException {
        assumeTrue(facade.capabilities(format).create(), "Немає утиліти для " + format);
        Path path = dir.resolve("архів" + format.defaultExtension());
        Archive archive = facade.createArchive(path, format, List.of(source), CreateOptions.defaults(), NO_PROGRESS, NO_CANCEL);

        Path extra = Files.writeString(dir.resolve("extra.txt"), "додано");
        facade.addEntries(archive, List.of(extra), "Документи", NO_PROGRESS, NO_CANCEL);
        assertTrue(archive.getRoot().find("Документи/extra.txt").isPresent());
        facade.deleteEntries(archive, List.of("Документи/extra.txt"), NO_PROGRESS, NO_CANCEL);
        assertFalse(archive.getRoot().find("Документи/extra.txt").isPresent());
        assertEquals(TestStatus.OK, facade.test(archive, NO_PROGRESS, NO_CANCEL).status());

        Path parts = dir.resolve("parts");
        List<ArchiveVolume> volumes = facade.split(archive, 100 * 1024, parts, NO_PROGRESS, NO_CANCEL);
        assertTrue(volumes.size() >= 3, "томів: " + volumes.size());
        Archive merged = facade.merge(volumes.getFirst().path(), dir.resolve("merged" + format.defaultExtension()),
                NO_PROGRESS, NO_CANCEL);

        Path out = dir.resolve("out");
        facade.extract(merged, List.of(), out, NO_PROGRESS, NO_CANCEL);
        assertArrayEquals(data, Files.readAllBytes(out.resolve("Документи/дані.bin")));
        assertTrue(facade.history(100).stream().allMatch(l -> l.status() == OperationStatus.SUCCESS));
    }

    @ParameterizedTest
    @EnumSource(value = ArchiveFormat.class, names = {"ZIP", "TAR_GZ", "RAR"})
    void splitNeverTouchesForeignFiles(ArchiveFormat format) throws IOException {
        assumeTrue(facade.capabilities(format).split());
        Archive archive = facade.createArchive(dir.resolve("a" + format.defaultExtension()), format, List.of(source),
                CreateOptions.defaults(), NO_PROGRESS, NO_CANCEL);
        Path parts = Files.createDirectories(dir.resolve("parts"));
        String name = format == ArchiveFormat.ZIP ? "a.zip" : format == ArchiveFormat.RAR ? "a.part1.rar" : "a.tar.gz.001";
        Path foreign = Files.writeString(parts.resolve(name), "важливі дані");
        assertThrows(FileAlreadyExistsException.class, () ->
                facade.split(archive, 100 * 1024, parts, NO_PROGRESS, NO_CANCEL));
        assertEquals("важливі дані", Files.readString(foreign));
    }

    @ParameterizedTest
    @EnumSource(value = ArchiveFormat.class, names = {"ZIP", "TAR_GZ"})
    void cancelledCreationLeavesNoFiles(ArchiveFormat format) throws IOException {
        Path folder = Files.createDirectories(dir.resolve("target"));
        CancellationToken token = new CancellationToken();
        assertThrows(CancellationException.class, () -> facade.createArchive(
                folder.resolve("x" + format.defaultExtension()), format, List.of(source), CreateOptions.defaults(),
                (done, total) -> token.cancel(), token));
        try (var files = Files.list(folder)) {
            assertEquals(0, files.count());
        }
        assertEquals(OperationStatus.CANCELLED, facade.history(1).getFirst().status());
    }

    @Test
    void opensTenThousandEntriesWithinThreeSeconds() throws IOException {
        Path zip = dir.resolve("big.zip");
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
            for (int i = 0; i < 10_000; i++) {
                out.putNextEntry(new ZipEntry("папка" + i % 100 + "/файл" + i + ".txt"));
                out.write(i);
                out.closeEntry();
            }
        }
        long start = System.nanoTime();
        Archive archive = facade.open(zip);
        long ms = (System.nanoTime() - start) / 1_000_000;
        assertEquals(10_000, facade.statistics(archive).getFileCount());
        assertTrue(ms < 3000, "відкриття тривало " + ms + " мс");
    }

    @Test
    void changingSharedArchiveRefreshesItsChecksum() throws IOException {
        Archive archive = facade.createArchive(dir.resolve("s.zip"), ArchiveFormat.ZIP, List.of(source),
                CreateOptions.defaults(), NO_PROGRESS, NO_CANCEL);
        String before = facade.share(archive).sha256();
        facade.addEntries(archive, List.of(Files.writeString(dir.resolve("n.txt"), "n")), "", NO_PROGRESS, NO_CANCEL);
        String after = facade.sharedArchives().getFirst().shared().sha256();
        assertFalse(before.equals(after));
        assertEquals(after, ua.kpi.archiver.core.checksum.ChecksumStrategy
                .of(ua.kpi.archiver.core.model.ChecksumAlgorithm.SHA256).compute(archive.getPath()));
    }
}
