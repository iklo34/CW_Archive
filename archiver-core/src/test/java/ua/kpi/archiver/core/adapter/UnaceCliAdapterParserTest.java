package ua.kpi.archiver.core.adapter;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** Розбір виводу {@code unace v} без запуску утиліти. */
class UnaceCliAdapterParserTest {

    private static final String OUTPUT = """
            UNACE v2.5     Copyright by ACE Compression Software      Jun 23 2006  12:40:21

            processing archive C:\\tmp\\old.ace
            created on 17.04.2006 with ver 2.0 by
              Date    |Time |Packed     |Size     |Ratio|File
             17.04.06 |12:12|        12 |      12 | 100%|  readme.txt
             01.02.99 |03:04|       500 |    2000 |  25%|  docs\\manual pages.txt
            listed: 2 files, totaling 2012 bytes (compressed 512)
            """;

    @Test
    void parsesEntriesAndRebuildsFolders() {
        FolderEntry root = UnaceCliAdapter.parseListing(OUTPUT);

        FileEntry readme = (FileEntry) root.find("readme.txt").orElseThrow();
        assertEquals(12, readme.getSize());
        assertEquals(LocalDateTime.of(2006, 4, 17, 12, 12), readme.getModifiedAt());

        FileEntry manual = (FileEntry) root.find("docs/manual pages.txt").orElseThrow();
        assertEquals(2000, manual.getSize());
        assertEquals(500, manual.getCompressedSize());
        assertEquals(LocalDateTime.of(1999, 2, 1, 3, 4), manual.getModifiedAt());
        assertTrue(root.find("docs").orElseThrow().isDirectory());
        assertEquals(2, root.getChildren().size());
    }
}
