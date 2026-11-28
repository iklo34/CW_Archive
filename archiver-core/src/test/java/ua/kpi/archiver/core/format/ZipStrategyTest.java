package ua.kpi.archiver.core.format;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class ZipStrategyTest {

    @TempDir
    Path tmp;

    private final ArchiveStrategy strategy = new ZipStrategy();
    private Path src;

    @BeforeEach
    void setUp() throws IOException {
        src = Files.createDirectories(tmp.resolve("src/project"));
        Files.writeString(src.resolve("a.txt"), "aaa");
        Files.createDirectories(src.resolve("lib"));
        Files.writeString(src.resolve("lib/b.txt"), "bbbb");
    }

    @Test
    void createReturnsOpenedArchive() throws IOException {
        Path target = tmp.resolve("out/project.zip");
        Archive archive = strategy.create(target, List.of(src), new CreateOptions(5, "test"),
                ProgressListener.NONE, CancellationToken.NONE);

        assertEquals("project.zip", archive.getName());
        assertEquals(ArchiveFormat.ZIP, archive.getFormat());
        assertEquals(Files.size(target), archive.getSize());
        assertEquals(5, archive.getCompressionLevel());
        assertEquals("test", archive.getComment());
        assertTrue(archive.getRoot().find("project/lib/b.txt").isPresent());
        assertEquals(List.of(target), listDir(target.getParent()), "тимчасових файлів не лишилося");
    }

    @Test
    void listAndExtract() throws IOException {
        Path target = tmp.resolve("p.zip");
        strategy.create(target, List.of(src), CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE);

        Archive archive = strategy.list(target);
        assertEquals(1, archive.getEntries().size());

        Path out = tmp.resolve("out");
        strategy.extract(archive, List.of("project/lib"), out, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals("bbbb", Files.readString(out.resolve("project/lib/b.txt")));
        assertFalse(Files.exists(out.resolve("project/a.txt")));
    }

    @Test
    void failedCreationKeepsExistingArchiveAndLeavesNoTempFiles() throws IOException {
        Path target = tmp.resolve("keep.zip");
        strategy.create(target, List.of(src), CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE);
        byte[] original = Files.readAllBytes(target);

        assertThrows(NoSuchFileException.class, () -> strategy.create(target, List.of(tmp.resolve("missing")),
                CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE));

        CancellationToken cancelled = new CancellationToken();
        cancelled.cancel();
        assertThrows(CancellationException.class, () -> strategy.create(target, List.of(src),
                CreateOptions.defaults(), ProgressListener.NONE, cancelled));

        assertArrayEquals(original, Files.readAllBytes(target));
        assertEquals(List.of(target), listDir(tmp).stream().filter(Files::isRegularFile).toList());
    }

    @Test
    void addIntoFolderAndReplaceExisting() throws IOException {
        Path target = tmp.resolve("p.zip");
        Archive archive = strategy.create(target, List.of(src), new CreateOptions(6, "коментар"),
                ProgressListener.NONE, CancellationToken.NONE);

        Path extra = Files.writeString(tmp.resolve("new.txt"), "new");
        Path replacement = Files.createDirectories(tmp.resolve("repl")).resolve("a.txt");
        Files.writeString(replacement, "replaced");

        strategy.add(archive, List.of(extra), "project/lib", ProgressListener.NONE, CancellationToken.NONE);
        strategy.add(archive, List.of(replacement), "project", ProgressListener.NONE, CancellationToken.NONE);

        assertTrue(archive.getRoot().find("project/lib/new.txt").isPresent());
        assertTrue(archive.getRoot().find("project/lib/b.txt").isPresent());
        assertEquals(Files.size(target), archive.getSize());

        Path out = tmp.resolve("out");
        strategy.extract(archive, List.of(), out, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals("replaced", Files.readString(out.resolve("project/a.txt")));
        assertEquals("new", Files.readString(out.resolve("project/lib/new.txt")));
        assertEquals("коментар", readZipComment(target), "коментар зберігається після зміни");
    }

    @Test
    void deleteFileAndFolderWithContent() throws IOException {
        Path target = tmp.resolve("p.zip");
        Archive archive = strategy.create(target, List.of(src), CreateOptions.defaults(),
                ProgressListener.NONE, CancellationToken.NONE);

        strategy.delete(archive, List.of("project/lib"), ProgressListener.NONE, CancellationToken.NONE);

        assertTrue(archive.getRoot().find("project/lib").isEmpty());
        assertTrue(archive.getRoot().find("project/lib/b.txt").isEmpty());
        assertTrue(archive.getRoot().find("project/a.txt").isPresent());
        assertEquals(List.of(target), listDir(tmp).stream().filter(Files::isRegularFile).toList());
    }

    private static String readZipComment(Path zip) throws IOException {
        try (java.util.zip.ZipFile z = new java.util.zip.ZipFile(zip.toFile())) {
            return z.getComment();
        }
    }

    @Test
    void zipSupportsAllOperations() {
        FormatCapabilities caps = strategy.capabilities();
        assertTrue(caps.create() && caps.modify() && caps.extract() && caps.test() && caps.split());
    }

    private static List<Path> listDir(Path dir) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            return s.toList();
        }
    }
}
