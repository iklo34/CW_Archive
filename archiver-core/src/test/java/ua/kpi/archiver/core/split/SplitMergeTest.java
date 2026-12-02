package ua.kpi.archiver.core.split;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.adapter.RarCliAdapter;
import ua.kpi.archiver.core.checksum.Sha256Strategy;
import ua.kpi.archiver.core.format.ArchiveStrategy;
import ua.kpi.archiver.core.format.RarStrategy;
import ua.kpi.archiver.core.format.TarGzStrategy;
import ua.kpi.archiver.core.format.ZipStrategy;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.ArchiveVolume;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.security.PasswordVault;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CancellationException;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SplitMergeTest {

    private static final long PART = 64 * 1024;

    @TempDir
    Path tmp;

    private Path src;
    private byte[] random;

    @BeforeEach
    void setUp() throws IOException {
        src = Files.createDirectories(tmp.resolve("src/data"));
        random = new byte[300_000];
        new Random(7).nextBytes(random);
        Files.write(src.resolve("random.bin"), random);
        Files.writeString(src.resolve("note.txt"), "нотатка");
    }

    private Archive create(ArchiveStrategy strategy, String name) throws IOException {
        return strategy.create(tmp.resolve(name), List.of(src), new CreateOptions(6, "коментар"),
                ProgressListener.NONE, CancellationToken.NONE);
    }

    private void assertVolumes(List<ArchiveVolume> volumes) throws IOException {
        assertTrue(volumes.size() >= 4, "очікується кілька томів: " + volumes.size());
        for (int i = 0; i < volumes.size(); i++) {
            ArchiveVolume v = volumes.get(i);
            assertEquals(i + 1, v.number());
            assertTrue(v.size() <= PART, "том " + v.path() + " більший за ліміт");
            assertEquals(new Sha256Strategy().compute(v.path()), v.checksum());
        }
    }

    private void assertMergedContent(ArchiveStrategy strategy, Path merged) throws IOException {
        Archive archive = strategy.list(merged);
        assertEquals(TestStatus.OK, strategy.test(archive, ProgressListener.NONE, CancellationToken.NONE).status());
        Path out = tmp.resolve("out-" + merged.getFileName());
        strategy.extract(archive, List.of(), out, ProgressListener.NONE, CancellationToken.NONE);
        assertArrayEquals(random, Files.readAllBytes(out.resolve("data/random.bin")));
    }

    @Test
    void zipNativeVolumesRoundTrip() throws IOException {
        ArchiveStrategy zip = new ZipStrategy();
        Archive archive = create(zip, "a.zip");
        Path parts = tmp.resolve("parts");

        List<ArchiveVolume> volumes = zip.split(archive, PART, parts, ProgressListener.NONE, CancellationToken.NONE);
        assertVolumes(volumes);
        assertEquals("a.z01", volumes.getFirst().path().getFileName().toString());
        assertEquals("a.zip", volumes.getLast().path().getFileName().toString());

        Path merged = tmp.resolve("merged.zip");
        zip.merge(volumes.getFirst().path(), merged, ProgressListener.NONE, CancellationToken.NONE);
        assertMergedContent(zip, merged);
    }

    @Test
    void tarGzRawPartsRoundTrip() throws IOException {
        ArchiveStrategy tgz = new TarGzStrategy();
        Archive archive = create(tgz, "a.tar.gz");

        List<ArchiveVolume> volumes = tgz.split(archive, PART, tmp.resolve("parts"),
                ProgressListener.NONE, CancellationToken.NONE);
        assertVolumes(volumes);
        assertEquals("a.tar.gz.001", volumes.getFirst().path().getFileName().toString());
        assertEquals(ArchiveFormat.TAR_GZ, VolumeSplitter.formatOf(volumes.get(2).path()).orElseThrow());

        Path merged = tmp.resolve("merged.tar.gz");
        tgz.merge(volumes.get(2).path(), merged, ProgressListener.NONE, CancellationToken.NONE);
        assertArrayEquals(Files.readAllBytes(archive.getPath()), Files.readAllBytes(merged));
    }

    @Test
    void cancelledSplitLeavesNoParts() throws IOException {
        ArchiveStrategy tgz = new TarGzStrategy();
        Archive archive = create(tgz, "a.tar.gz");
        Path parts = tmp.resolve("parts");
        CancellationToken token = new CancellationToken();

        assertThrows(CancellationException.class, () -> tgz.split(archive, PART, parts,
                (done, total) -> {
                    if (done > PART) {
                        token.cancel();
                    }
                }, token));
        try (Stream<Path> files = Files.list(parts)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void rejectsTooSmallParts() throws IOException {
        ArchiveStrategy zip = new ZipStrategy();
        Archive archive = create(zip, "a.zip");
        assertThrows(IllegalArgumentException.class, () -> zip.split(archive, 1000, tmp.resolve("p"),
                ProgressListener.NONE, CancellationToken.NONE));
    }

    @Test
    void volumeNamesMapToFormats() {
        assertEquals("a.rar", VolumeSplitter.mergedName(Path.of("a.part3.rar")));
        assertEquals("a.zip", VolumeSplitter.mergedName(Path.of("a.z02")));
        assertEquals(ArchiveFormat.RAR, VolumeSplitter.formatOf(Path.of("x.part01.rar")).orElseThrow());
        assertEquals(ArchiveFormat.ZIP, VolumeSplitter.formatOf(Path.of("x.zip.004")).orElseThrow());
    }

    @Test
    void rarNativeVolumesRoundTrip() throws IOException {
        RarCliAdapter adapter = RarCliAdapter.detect(new PasswordVault());
        assumeTrue(adapter.canWrite(), "утиліта rar не знайдена");
        ArchiveStrategy rar = new RarStrategy(adapter);
        Archive archive = rar.create(tmp.resolve("a.rar"), List.of(src), new CreateOptions(0, "коментар"),
                ProgressListener.NONE, CancellationToken.NONE);

        List<ArchiveVolume> volumes = rar.split(archive, PART, tmp.resolve("parts"),
                ProgressListener.NONE, CancellationToken.NONE);
        assertVolumes(volumes);
        assertTrue(volumes.getFirst().path().getFileName().toString().matches("a\\.part0*1\\.rar"));

        Path merged = tmp.resolve("merged.rar");
        rar.merge(volumes.get(1).path(), merged, ProgressListener.NONE, CancellationToken.NONE);
        assertMergedContent(rar, merged);
        assertEquals("коментар", rar.list(merged).getComment().strip());
    }
}
