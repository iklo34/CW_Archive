package ua.kpi.archiver.core.facade;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.EncryptionMethod;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import ua.kpi.archiver.core.adapter.ToolPaths;
import ua.kpi.archiver.core.format.MetadataChange;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveVolume;
import ua.kpi.archiver.core.model.OperationLog;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.repository.Database;
import ua.kpi.archiver.core.security.PasswordRequiredException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Запаролені архіви: ZIP створює Zip4j, RAR — реальна утиліта rar (без неї тести RAR пропускаються). */
class PasswordIntegrationTest {

    private static final String PASSWORD = "Пароль 1";

    @TempDir
    Path dir;

    private ArchiveManagerFacade facade;
    private Path file;

    @BeforeEach
    void setUp() throws IOException {
        facade = new ArchiveManagerFacade(Database.open(dir.resolve("db/archiver.db")));
        byte[] data = new byte[300_000];
        new Random(1).nextBytes(data);
        file = Files.write(dir.resolve("дані.bin"), data);
    }

    @ParameterizedTest
    @EnumSource(value = EncryptionMethod.class, names = {"ZIP_STANDARD", "AES"})
    void encryptedZipAsksForPassword(EncryptionMethod method) throws Exception {
        Path zip = dir.resolve("s.zip");
        ZipParameters params = new ZipParameters();
        params.setEncryptFiles(true);
        params.setEncryptionMethod(method);
        // ZipCrypto кодує пароль по-різному в різних архіваторах, тому тут лише ASCII.
        String password = method == EncryptionMethod.AES ? PASSWORD : "secret";
        try (ZipFile z = new ZipFile(zip.toFile(), password.toCharArray())) {
            z.addFile(file.toFile(), params);
        }

        Archive archive = facade.open(zip);
        assertPasswordFlow(archive, password);

        byte[] before = Files.readAllBytes(zip);
        Path extra = Files.writeString(dir.resolve("extra.txt"), "x");
        assertThrows(IOException.class, () -> facade.addEntries(archive, List.of(extra), "",
                ProgressListener.NONE, CancellationToken.NONE));
        assertThrows(IOException.class, () -> facade.editMetadata(archive,
                new MetadataChange("коментар", List.of(), null, null), CancellationToken.NONE));
        assertThrows(IOException.class, () -> facade.split(archive, 100_000, dir.resolve("parts"),
                ProgressListener.NONE, CancellationToken.NONE));
        assertArrayEquals(before, Files.readAllBytes(zip));

        byte[] damaged = before.clone();
        damaged[150_000] ^= 0x55;
        Files.write(zip, damaged);
        assertEquals(TestStatus.DAMAGED, test(archive).status());
    }

    @Test
    void encryptedRarKeepsEncryptionThroughChanges() throws Exception {
        Path rar = createRar("-p", "d.rar");
        Archive archive = facade.open(rar);
        assertPasswordFlow(archive, PASSWORD);
        assertModificationsKeepEncryption(archive, "-p");
    }

    @Test
    void rarWithEncryptedNamesAsksForPasswordOnOpen() throws Exception {
        Path rar = createRar("-hp", "h.rar");
        assertFalse(assertThrows(PasswordRequiredException.class, () -> facade.open(rar)).isWrongPassword());
        facade.setPassword(rar, "ні");
        assertTrue(assertThrows(PasswordRequiredException.class, () -> facade.open(rar)).isWrongPassword());
        facade.setPassword(rar, PASSWORD);
        Archive archive = facade.open(rar);
        assertEquals(TestStatus.OK, test(archive).status());
        assertModificationsKeepEncryption(archive, "-hp");
    }

    @ParameterizedTest
    @ValueSource(strings = {"-", "a\"b"})
    void unsafeRarPasswordIsRejectedAndForgotten(String password) throws Exception {
        Path rar = createRar("-hp", "x.rar");
        facade.setPassword(rar, password);
        IOException e = assertThrows(IOException.class, () -> facade.open(rar));
        assertFalse(e instanceof PasswordRequiredException);
        assertThrows(PasswordRequiredException.class, () -> facade.open(rar));
    }

    private void assertPasswordFlow(Archive archive, String password) throws Exception {
        Path out = dir.resolve("out-" + archive.getName());
        assertFalse(assertThrows(PasswordRequiredException.class, () -> test(archive)).isWrongPassword());
        facade.setPassword(archive.getPath(), "wrong");
        assertTrue(assertThrows(PasswordRequiredException.class, () -> extract(archive, out)).isWrongPassword());
        assertFalse(Files.exists(out.resolve("дані.bin")));
        facade.setPassword(archive.getPath(), password);
        extract(archive, out);
        assertEquals(-1, Files.mismatch(file, out.resolve("дані.bin")));
        assertEquals(TestStatus.OK, test(archive).status());
        for (OperationLog log : facade.history(100)) {
            assertFalse(String.valueOf(log.details()).contains(password), "пароль у журналі");
        }
    }

    private void assertModificationsKeepEncryption(Archive archive, String kind) throws Exception {
        Path extra = Files.writeString(dir.resolve("extra.txt"), "x");
        facade.addEntries(archive, List.of(extra), "", ProgressListener.NONE, CancellationToken.NONE);
        facade.editMetadata(archive, new MetadataChange("коментар", List.of(), null, null), CancellationToken.NONE);
        assertEquals("коментар", archive.getComment().strip());
        assertLocked(archive.getPath(), "extra.txt", kind);
        facade.deleteEntries(archive, List.of("extra.txt"), ProgressListener.NONE, CancellationToken.NONE);
        assertLocked(archive.getPath(), "дані.bin", kind);

        List<ArchiveVolume> parts = facade.split(archive, 100_000, dir.resolve("parts"),
                ProgressListener.NONE, CancellationToken.NONE);
        assertTrue(parts.size() > 1);
        Path first = parts.getFirst().path();
        assertLocked(first, "дані.bin", kind);
        Path merged = dir.resolve("merged.rar");
        assertThrows(PasswordRequiredException.class, () -> merge(first, merged));
        facade.setPassword(first, PASSWORD);
        Archive joined = merge(first, merged);
        assertEquals(TestStatus.OK, test(joined).status());
        assertLocked(merged, "дані.bin", kind);
    }

    /** Без пароля rar не має читати запис, а для -hp — і список імен. */
    private void assertLocked(Path rar, String entry, String kind) throws Exception {
        assertEquals(11, rar("t", "-p-", rar.toString(), entry));
        assertEquals(kind.equals("-hp") ? 11 : 0, rar("v", "-p-", rar.toString()));
        assertEquals(0, rar("t", "-p" + PASSWORD, rar.toString(), entry));
    }

    private Path createRar(String kind, String name) throws Exception {
        assumeTrue(ToolPaths.detect().rar() != null, "утиліта rar не знайдена");
        Path rar = dir.resolve(name);
        assertEquals(0, rar("a", "-ep1", kind + PASSWORD, rar.toString(), file.toString()));
        return rar;
    }

    private int rar(String... args) throws Exception {
        List<String> command = new java.util.ArrayList<>(List.of(ToolPaths.detect().rar().toString()));
        command.addAll(List.of(args));
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        process.getOutputStream().close();
        process.getInputStream().readAllBytes();
        return process.waitFor();
    }

    private Archive merge(Path volume, Path output) throws IOException {
        return facade.merge(volume, output, ProgressListener.NONE, CancellationToken.NONE);
    }

    private void extract(Archive archive, Path out) throws IOException {
        facade.extract(archive, List.of(), out, ProgressListener.NONE, CancellationToken.NONE);
    }

    private ua.kpi.archiver.core.model.TestResult test(Archive archive) throws IOException {
        return facade.test(archive, ProgressListener.NONE, CancellationToken.NONE);
    }
}
