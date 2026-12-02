package ua.kpi.archiver.core.format;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.adapter.ProcessRunner;
import ua.kpi.archiver.core.adapter.RarCliAdapter;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.security.PasswordVault;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Інтеграційні тести з реальною утилітою rar; пропускаються, якщо її не встановлено. */
class RarStrategyTest {

    @TempDir
    Path tmp;

    private RarStrategy strategy;
    private Path src;

    @BeforeEach
    void setUp() throws IOException {
        RarCliAdapter adapter = RarCliAdapter.detect(new PasswordVault());
        assumeTrue(adapter.canWrite(), "утиліта rar не знайдена");
        strategy = new RarStrategy(adapter);

        src = Files.createDirectories(tmp.resolve("src/проєкт"));
        Files.writeString(src.resolve("файл з пробілом.txt"), "дані ".repeat(1000));
        Files.createDirectories(src.resolve("порожня"));
        Files.createDirectories(src.resolve("sub"));
        Files.writeString(src.resolve("sub/b.txt"), "bbb");
    }

    @Test
    void createListExtractWithComment() throws IOException {
        Path target = tmp.resolve("out.rar");
        Archive archive = strategy.create(target, List.of(src), new CreateOptions(9, "коментар"),
                ProgressListener.NONE, CancellationToken.NONE);

        byte[] content = Files.readAllBytes(src.resolve("файл з пробілом.txt"));
        CRC32 crc = new CRC32();
        crc.update(content);
        FileEntry file = (FileEntry) archive.getRoot().find("проєкт/файл з пробілом.txt").orElseThrow();
        assertEquals(content.length, file.getSize());
        assertEquals(crc.getValue(), file.getCrc32());
        assertTrue(archive.getRoot().find("проєкт/порожня").orElseThrow().isDirectory());

        Path out = tmp.resolve("out");
        strategy.extract(archive, List.of("проєкт/sub"), out, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals("bbb", Files.readString(out.resolve("проєкт/sub/b.txt")));
        assertFalse(Files.exists(out.resolve("проєкт/файл з пробілом.txt")));
    }

    @Test
    void singleFileSourceDoesNotPickUpSameNamesFromSubfolders() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("decoy"));
        Files.writeString(dir.resolve("top.txt"), "1");
        Files.createDirectories(dir.resolve("x"));
        Files.writeString(dir.resolve("x/top.txt"), "2");

        Archive archive = strategy.create(tmp.resolve("d.rar"), List.of(dir.resolve("top.txt")),
                CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(1, archive.getEntries().size());
        assertTrue(archive.getRoot().find("x/top.txt").isEmpty());
    }

    @Test
    void listsArchiveWithLongListing() throws IOException {
        Path many = Files.createDirectories(tmp.resolve("many"));
        for (int i = 0; i < 1500; i++) {
            Files.writeString(many.resolve("file-" + i + ".txt"), "x");
        }
        Archive archive = strategy.create(tmp.resolve("many.rar"), List.of(many), CreateOptions.defaults(),
                ProgressListener.NONE, CancellationToken.NONE);
        FolderEntry folder = (FolderEntry) archive.getRoot().find("many").orElseThrow();
        assertEquals(1500, folder.getChildren().size());
    }

    @Test
    void addAndDelete() throws IOException {
        Path target = tmp.resolve("out.rar");
        Archive archive = strategy.create(target, List.of(src), CreateOptions.defaults(),
                ProgressListener.NONE, CancellationToken.NONE);

        Path extra = Files.writeString(tmp.resolve("нове.txt"), "new");
        strategy.add(archive, List.of(extra), "проєкт/нова папка", ProgressListener.NONE, CancellationToken.NONE);
        assertTrue(archive.getRoot().find("проєкт/нова папка/нове.txt").isPresent());

        strategy.delete(archive, List.of("проєкт/sub"), ProgressListener.NONE, CancellationToken.NONE);
        assertTrue(archive.getRoot().find("проєкт/sub").isEmpty());
        assertTrue(archive.getRoot().find("проєкт/файл з пробілом.txt").isPresent());
    }

    @Test
    void deletingEverythingFailsAndKeepsOriginal() throws IOException {
        Path target = tmp.resolve("out.rar");
        Archive archive = strategy.create(target, List.of(src), CreateOptions.defaults(),
                ProgressListener.NONE, CancellationToken.NONE);
        byte[] before = Files.readAllBytes(target);

        assertThrows(IOException.class, () -> strategy.delete(archive, List.of("проєкт"),
                ProgressListener.NONE, CancellationToken.NONE));
        assertArrayEquals(before, Files.readAllBytes(target));
    }

    @Test
    void testDetectsCorruptedEntry() throws IOException {
        Path dir = Files.createDirectories(tmp.resolve("t"));
        byte[] random = new byte[200_000];
        new java.util.Random(1).nextBytes(random);
        Files.write(dir.resolve("r1.bin"), random);
        Files.writeString(dir.resolve("s.txt"), "small");
        Archive archive = strategy.create(tmp.resolve("t.rar"), List.of(dir.resolve("r1.bin"), dir.resolve("s.txt")),
                new CreateOptions(0, null), ProgressListener.NONE, CancellationToken.NONE);

        assertEquals(TestStatus.OK, strategy.test(archive, ProgressListener.NONE, CancellationToken.NONE).status());

        byte[] data = Files.readAllBytes(archive.getPath());
        data[100_000] ^= (byte) 0xFF;
        Files.write(archive.getPath(), data);
        TestResult result = strategy.test(archive, ProgressListener.NONE, CancellationToken.NONE);
        assertEquals(TestStatus.DAMAGED, result.status(), result.message());
        assertEquals(1, result.damagedEntries(), result.message());
        assertTrue(result.message().contains("r1.bin"));
    }

    @Test
    void readOnlyWithoutRar() {
        RarStrategy noRar = new RarStrategy(new RarCliAdapter(null, Path.of("unrar"), new ProcessRunner(), new PasswordVault()));
        assertFalse(noRar.capabilities().create());
        assertTrue(noRar.capabilities().extract());
        RarStrategy none = new RarStrategy(new RarCliAdapter(null, null, new ProcessRunner(), new PasswordVault()));
        assertFalse(none.capabilities().extract());
    }
}
