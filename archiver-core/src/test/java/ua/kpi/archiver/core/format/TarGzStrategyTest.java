package ua.kpi.archiver.core.format;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.visitor.SizeStatisticsVisitor;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class TarGzStrategyTest {

    @TempDir
    Path tmp;

    private final ArchiveStrategy strategy = new TarGzStrategy();
    private Path src;
    private final String longName = "дуже-довге-ім'я-файлу-".repeat(6) + ".txt";

    @BeforeEach
    void setUp() throws IOException {
        src = Files.createDirectories(tmp.resolve("src/data"));
        Files.writeString(src.resolve("a.txt"), "a".repeat(10_000));
        Files.createDirectories(src.resolve("sub/empty"));
        Files.writeString(src.resolve("sub").resolve(longName), "long");
    }

    @Test
    void createListExtract() throws IOException {
        Path target = tmp.resolve("data.tar.gz");
        Archive archive = strategy.create(target, List.of(src), new CreateOptions(9, null),
                ProgressListener.NONE, CancellationToken.NONE);

        assertEquals(ArchiveFormat.TAR_GZ, archive.getFormat());
        FileEntry a = (FileEntry) archive.getRoot().find("data/a.txt").orElseThrow();
        assertEquals(10_000, a.getSize());
        assertEquals(ArchiveEntry.UNKNOWN_SIZE, a.getCompressedSize());
        assertTrue(archive.getRoot().find("data/sub/" + longName).isPresent(), "довгі кириличні імена");
        assertTrue(archive.getRoot().find("data/sub/empty").orElseThrow().isDirectory());
        assertTrue(archive.getSize() < 10_000);

        SizeStatisticsVisitor stats = new SizeStatisticsVisitor();
        archive.accept(stats);
        assertEquals(2, stats.getFileCount());
        assertEquals(-1, stats.getCompressionRatio());

        Path out = tmp.resolve("out");
        AtomicLong done = new AtomicLong();
        strategy.extract(archive, List.of(), out, (d, t) -> done.set(d), CancellationToken.NONE);
        assertEquals("a".repeat(10_000), Files.readString(out.resolve("data/a.txt")));
        assertEquals("long", Files.readString(out.resolve("data/sub/" + longName)));
        assertTrue(Files.isDirectory(out.resolve("data/sub/empty")));
        assertEquals(Files.size(target), done.get(), "прогрес рахується за стиснутими байтами");
    }

    @Test
    void addAndDeleteByRepacking() throws IOException {
        Path target = tmp.resolve("data.tar.gz");
        Archive archive = strategy.create(target, List.of(src), CreateOptions.defaults(),
                ProgressListener.NONE, CancellationToken.NONE);

        Path extra = Files.writeString(tmp.resolve("b.txt"), "bbb");
        strategy.add(archive, List.of(extra), "data/sub", ProgressListener.NONE, CancellationToken.NONE);
        assertTrue(archive.getRoot().find("data/sub/b.txt").isPresent());
        assertTrue(archive.getRoot().find("data/a.txt").isPresent());

        strategy.delete(archive, List.of("data/sub"), ProgressListener.NONE, CancellationToken.NONE);
        assertTrue(archive.getRoot().find("data/sub").isEmpty());

        Path out = tmp.resolve("out");
        strategy.extract(archive, List.of(), out, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals("a".repeat(10_000), Files.readString(out.resolve("data/a.txt")));
        assertFalse(Files.exists(out.resolve("data/sub")));
    }

    @Test
    void refusesZipSlipEntries() throws IOException {
        Path evil = tmp.resolve("evil.tar.gz");
        byte[] data = "pwned".getBytes(StandardCharsets.UTF_8);
        try (OutputStream raw = Files.newOutputStream(evil);
             TarArchiveOutputStream out = new TarArchiveOutputStream(new GzipCompressorOutputStream(raw))) {
            TarArchiveEntry e = new TarArchiveEntry("../evil.txt", true);
            e.setSize(data.length);
            out.putArchiveEntry(e);
            out.write(data);
            out.closeArchiveEntry();
        }
        Archive archive = strategy.list(evil);
        assertThrows(IOException.class, () -> strategy.extract(archive, List.of(), tmp.resolve("dest"),
                ProgressListener.NONE, CancellationToken.NONE));
        assertFalse(Files.exists(tmp.resolve("evil.txt")));
    }

    @Test
    void capabilitiesHaveNoComment() {
        assertFalse(strategy.capabilities().editComment());
        assertTrue(strategy.capabilities().modify());
    }
}
