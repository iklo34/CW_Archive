package ua.kpi.archiver.core.format;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.adapter.RarCliAdapter;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.security.PasswordVault;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MetadataEditTest {

    @TempDir
    Path tmp;

    private Path src;
    private final LocalDateTime date = LocalDateTime.of(2020, 1, 15, 10, 30);

    @BeforeEach
    void setUp() throws IOException {
        src = Files.createDirectories(tmp.resolve("src/data"));
        Files.createDirectories(src.resolve("docs"));
        Files.writeString(src.resolve("docs/a.txt"), "a".repeat(5000));
        Files.writeString(src.resolve("b.txt"), "b");
    }

    private Archive create(ArchiveStrategy strategy, String name, String comment) throws IOException {
        return strategy.create(tmp.resolve(name), List.of(src), new CreateOptions(6, comment),
                ProgressListener.NONE, CancellationToken.NONE);
    }

    @Test
    void zipCommentIsReadChangedAndRemoved() throws IOException {
        ArchiveStrategy zip = new ZipStrategy();
        Archive archive = create(zip, "c.zip", "початковий");
        assertEquals("початковий", zip.list(archive.getPath()).getComment());

        zip.editMetadata(archive, MetadataChange.comment("новий коментар"), CancellationToken.NONE);
        assertEquals("новий коментар", zip.list(archive.getPath()).getComment());

        zip.editMetadata(archive, MetadataChange.comment(""), CancellationToken.NONE);
        assertNull(zip.list(archive.getPath()).getComment());
    }

    @Test
    void zipDatesAndAttributesOfSelectedFolder() throws IOException {
        ArchiveStrategy zip = new ZipStrategy();
        Archive archive = create(zip, "d.zip", "коментар");
        LocalDateTime before = archive.getRoot().find("data/b.txt").orElseThrow().getModifiedAt();

        zip.editMetadata(archive, new MetadataChange(null, List.of("data/docs"), date, "rw-r-----"),
                CancellationToken.NONE);

        Archive reread = zip.list(archive.getPath());
        assertEquals(date, reread.getRoot().find("data/docs/a.txt").orElseThrow().getModifiedAt());
        assertEquals("rw-r-----", reread.getRoot().find("data/docs/a.txt").orElseThrow().getAttributes());
        assertEquals(date, reread.getRoot().find("data/docs").orElseThrow().getModifiedAt());
        assertEquals(before, reread.getRoot().find("data/b.txt").orElseThrow().getModifiedAt());
        assertEquals("коментар", reread.getComment(), "коментар зберігається");
        assertEquals(TestStatus.OK, zip.test(reread, ProgressListener.NONE, CancellationToken.NONE).status());
    }

    @Test
    void tarGzDatesAndAttributes() throws IOException {
        ArchiveStrategy tgz = new TarGzStrategy();
        Archive archive = create(tgz, "t.tar.gz", null);

        tgz.editMetadata(archive, new MetadataChange(null, List.of(), date, "rwxr-x---"), CancellationToken.NONE);

        Archive reread = tgz.list(archive.getPath());
        assertEquals(date, reread.getRoot().find("data/b.txt").orElseThrow().getModifiedAt());
        assertEquals("rwxr-x---", reread.getRoot().find("data/docs/a.txt").orElseThrow().getAttributes());
        Path out = tmp.resolve("out");
        tgz.extract(reread, List.of(), out, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals("a".repeat(5000), Files.readString(out.resolve("data/docs/a.txt")));
    }

    @Test
    void unsupportedChangesAreRejectedWithoutTouchingTheFile() throws IOException {
        ArchiveStrategy tgz = new TarGzStrategy();
        Archive archive = create(tgz, "t.tar.gz", null);
        byte[] before = Files.readAllBytes(archive.getPath());

        assertThrows(UnsupportedOperationException.class,
                () -> tgz.editMetadata(archive, MetadataChange.comment("x"), CancellationToken.NONE));
        assertThrows(IllegalArgumentException.class, () -> tgz.editMetadata(archive,
                new MetadataChange(null, List.of(), null, "rwx"), CancellationToken.NONE));
        assertArrayEquals(before, Files.readAllBytes(archive.getPath()));
    }

    @Test
    void rarComment() throws IOException {
        RarCliAdapter adapter = RarCliAdapter.detect(new PasswordVault());
        assumeTrue(adapter.canWrite(), "утиліта rar не знайдена");
        ArchiveStrategy rar = new RarStrategy(adapter);
        Archive archive = create(rar, "c.rar", "коментар RAR");
        assertEquals("коментар RAR", archive.getComment().strip());

        rar.editMetadata(archive, MetadataChange.comment("змінений"), CancellationToken.NONE);
        assertEquals("змінений", archive.getComment().strip());

        rar.editMetadata(archive, MetadataChange.comment(""), CancellationToken.NONE);
        assertNull(archive.getComment());
        assertThrows(UnsupportedOperationException.class, () -> rar.editMetadata(archive,
                new MetadataChange(null, List.of(), date, null), CancellationToken.NONE));
    }
}
