package ua.kpi.archiver.core.adapter;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.FileEntry;

import static org.junit.jupiter.api.Assertions.*;

/** Розбір локалізованого виводу {@code rar t}. */
class CliTestVerifierTest {

    private static FileEntry file(String path) {
        return new FileEntry(path, 1, 1, null, null, 0);
    }

    @Test
    void detectsDamagedAndIntactEntries() {
        String output = """
                Тестирование архива k2.rar

                Проверка    r1.bin                                                        99%
                r1.bin                                     - ошибка контрольной суммы
                Проверка    s.txt                                                        100%  OK\s
                """;
        CliTestVerifier verifier = new CliTestVerifier(new ProcessRunner.Result(3, output), "RAR: помилка");
        assertEquals("ошибка контрольной суммы", verifier.verify(file("r1.bin")));
        assertNull(verifier.verify(file("s.txt")));
        assertNull(verifier.archiveError());
    }

    @Test
    void archiveLevelErrorWhenNoEntryIsBlamed() {
        String output = "Не удается открыть том k.part2.rar\n";
        CliTestVerifier verifier = new CliTestVerifier(new ProcessRunner.Result(2, output), "RAR: критична помилка");
        assertNotNull(verifier.archiveError());
        assertTrue(verifier.archiveError().contains("k.part2.rar"));
    }

    @Test
    void successfulExitMeansAllOk() {
        CliTestVerifier verifier = new CliTestVerifier(new ProcessRunner.Result(0, ""), "");
        assertNull(verifier.verify(file("a/b.txt")));
        assertNull(verifier.archiveError());
    }
}
