package ua.kpi.archiver.core.adapter;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.security.PasswordVault;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;

class CommonsCompressZipAdapterTest {

    @TempDir
    Path tmp;

    private final ArchiveEngine engine = new CommonsCompressZipAdapter(new PasswordVault());
    private Path sources;

    @BeforeEach
    void prepareSources() throws IOException {
        sources = Files.createDirectories(tmp.resolve("src"));
        Files.createDirectories(sources.resolve("docs/empty"));
        Files.writeString(sources.resolve("docs/звіт.txt"), "Звіт про роботу".repeat(100));
        Files.writeString(sources.resolve("readme.txt"), "hello");
    }

    @Test
    void createListExtractRoundTrip() throws IOException {
        Path zip = tmp.resolve("out.zip");
        AtomicLong lastDone = new AtomicLong();
        engine.create(zip, List.of(sources.resolve("docs"), sources.resolve("readme.txt")),
                new CreateOptions(9, "коментар"), (done, total) -> lastDone.set(done), CancellationToken.NONE);

        long expectedBytes = Files.size(sources.resolve("docs/звіт.txt")) + 5;
        assertEquals(expectedBytes, lastDone.get());

        FolderEntry root = engine.list(zip);
        FileEntry report = (FileEntry) root.find("docs/звіт.txt").orElseThrow();
        byte[] content = Files.readAllBytes(sources.resolve("docs/звіт.txt"));
        CRC32 crc = new CRC32();
        crc.update(content);
        assertEquals(crc.getValue(), report.getCrc32());
        assertEquals(content.length, report.getSize());
        assertTrue(report.getCompressedSize() < report.getSize());
        assertTrue(root.find("docs/empty").orElseThrow().isDirectory());

        Path out = tmp.resolve("out");
        engine.extract(zip, List.of(), out, ProgressListener.NONE, CancellationToken.NONE);
        assertArrayEquals(content, Files.readAllBytes(out.resolve("docs/звіт.txt")));
        assertEquals("hello", Files.readString(out.resolve("readme.txt")));
        assertTrue(Files.isDirectory(out.resolve("docs/empty")));
    }

    @Test
    void extractsOnlySelectedEntries() throws IOException {
        Path zip = tmp.resolve("out.zip");
        engine.create(zip, List.of(sources.resolve("docs"), sources.resolve("readme.txt")),
                CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE);

        Path out = tmp.resolve("sel");
        engine.extract(zip, List.of("docs"), out, ProgressListener.NONE, CancellationToken.NONE);
        assertTrue(Files.exists(out.resolve("docs/звіт.txt")));
        assertFalse(Files.exists(out.resolve("readme.txt")));
    }

    @Test
    void refusesZipSlipEntries() throws IOException {
        Path zip = tmp.resolve("evil.zip");
        try (ZipArchiveOutputStream out = new ZipArchiveOutputStream(zip)) {
            out.putArchiveEntry(new ZipArchiveEntry("../evil.txt"));
            out.write("pwned".getBytes(StandardCharsets.UTF_8));
            out.closeArchiveEntry();
        }
        Path dest = tmp.resolve("dest");
        assertThrows(IOException.class,
                () -> engine.extract(zip, List.of(), dest, ProgressListener.NONE, CancellationToken.NONE));
        assertFalse(Files.exists(tmp.resolve("evil.txt")));
    }

    @Test
    void cancellationStopsCreation() {
        CancellationToken token = new CancellationToken();
        token.cancel();
        assertThrows(CancellationException.class, () -> engine.create(tmp.resolve("c.zip"),
                List.of(sources), CreateOptions.defaults(), ProgressListener.NONE, token));
    }
}
