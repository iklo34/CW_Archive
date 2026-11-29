package ua.kpi.archiver.core.adapter;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** Розбір виводу {@code rar v} без запуску утиліти. */
class RarCliAdapterParserTest {

    private static final String OUTPUT = """
            Комментарий архива:
            коментар 2026-11-29 18:30 не є записом
            Архив: t.rar
            Детали: RAR 5

             Атрибуты    Размер  В архиве Сжатие   Дата    Время Конт.сумма Имя
            ----------- ---------  -------- ----- ---------- -----  --------  ----
                ..A....         2         2 100%  2026-11-29 18:30  46EA081F  проєкт\\b c.txt
             *  ..A....   1048576     51234   4%  2026-11-28 09:05  00000001  проєкт\\вкладена\\зашифрований.bin
                ...D...         0         0   0%  2026-11-29 18:30            проєкт\\порожня
             -rw-r--r--       100        60  60%  2025-01-02 03:04  ABCDEF12  unix/file.txt
             drwxr-xr-x         0         0   0%  2025-01-02 03:04            unix
            ----------- ---------  -------- ----- ---------- -----  --------  ----
                          1048678   51296   4%                              5
            """;

    @Test
    void parsesFilesFoldersAndCrc() {
        FolderEntry root = RarCliAdapter.parseVerboseListing(OUTPUT);
        assertEquals(2, root.getChildren().size(), "рядки поза таблицею ігноруються");

        FileEntry b = (FileEntry) root.find("проєкт/b c.txt").orElseThrow();
        assertEquals(2, b.getSize());
        assertEquals(0x46EA081FL, b.getCrc32());
        assertEquals(LocalDateTime.of(2026, 11, 29, 18, 30), b.getModifiedAt());

        FileEntry enc = (FileEntry) root.find("проєкт/вкладена/зашифрований.bin").orElseThrow();
        assertEquals(1048576, enc.getSize());
        assertEquals(51234, enc.getCompressedSize());

        assertTrue(root.find("проєкт/порожня").orElseThrow().isDirectory());
        assertTrue(root.find("unix").orElseThrow().isDirectory());
        assertEquals("rw-r--r--", root.find("unix/file.txt").orElseThrow().getAttributes());
    }

    @Test
    void mapsCompressionLevels() {
        assertEquals(0, RarCliAdapter.rarLevel(0));
        assertEquals(3, RarCliAdapter.rarLevel(6));
        assertEquals(5, RarCliAdapter.rarLevel(9));
    }
}
