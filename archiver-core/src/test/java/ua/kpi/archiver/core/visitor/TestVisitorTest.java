package ua.kpi.archiver.core.visitor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.format.ArchiveStrategy;
import ua.kpi.archiver.core.format.TarGzStrategy;
import ua.kpi.archiver.core.format.ZipStrategy;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Тестування архівів на пошкодження для форматів на Commons Compress. */
class TestVisitorTest {

    @TempDir
    Path tmp;

    private Path createSources() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("src/data"));
        byte[] random = new byte[300_000];
        new Random(42).nextBytes(random);
        Files.write(dir.resolve("big.bin"), random);
        Files.writeString(dir.resolve("small.txt"), "small");
        return dir;
    }

    private Archive create(ArchiveStrategy strategy, String name) throws IOException {
        return strategy.create(tmp.resolve(name), List.of(createSources()), new CreateOptions(0, null),
                ProgressListener.NONE, CancellationToken.NONE);
    }

    @Test
    void intactZipPasses() throws IOException {
        ArchiveStrategy zip = new ZipStrategy();
        TestResult result = zip.test(create(zip, "ok.zip"), ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(TestStatus.OK, result.status());
        assertEquals(0, result.damagedEntries());
        assertTrue(result.message().startsWith("Перевірено записів: 2"));
    }

    @Test
    void corruptedZipEntryIsReported() throws IOException {
        ArchiveStrategy zip = new ZipStrategy();
        Archive archive = create(zip, "bad.zip");
        flipByte(archive.getPath(), 150_000);

        TestResult result = zip.test(zip.list(archive.getPath()), ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(TestStatus.DAMAGED, result.status());
        assertEquals(1, result.damagedEntries());
        assertTrue(result.message().contains("data/big.bin"), result.message());
        assertFalse(result.message().contains("data/small.txt —"), result.message());
    }

    @Test
    void truncatedTarGzIsReported() throws IOException {
        ArchiveStrategy tgz = new TarGzStrategy();
        Archive archive = create(tgz, "bad.tar.gz");
        Archive listed = tgz.list(archive.getPath());
        byte[] data = Files.readAllBytes(archive.getPath());
        Files.write(archive.getPath(), java.util.Arrays.copyOf(data, data.length / 2));

        TestResult result = tgz.test(listed, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(TestStatus.DAMAGED, result.status());
        assertTrue(result.damagedEntries() >= 1);
        assertTrue(result.message().contains("Помилка архіву"), result.message());
    }

    @Test
    void intactTarGzPasses() throws IOException {
        ArchiveStrategy tgz = new TarGzStrategy();
        TestResult result = tgz.test(create(tgz, "ok.tar.gz"), ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(TestStatus.OK, result.status(), result.message());
    }

    @Test
    void notAnArchiveGivesError() throws IOException {
        ArchiveStrategy zip = new ZipStrategy();
        Archive archive = create(zip, "x.zip");
        Files.writeString(archive.getPath(), "це не архів");
        TestResult result = zip.test(archive, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(TestStatus.ERROR, result.status());
    }

    private static void flipByte(Path file, int offset) throws IOException {
        byte[] data = Files.readAllBytes(file);
        data[offset] ^= (byte) 0xFF;
        Files.write(file, data);
    }
}
