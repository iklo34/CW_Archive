package ua.kpi.archiver.core.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchiveFormatTest {

    @Test
    void detectsFormatByExtensionIgnoringCase() {
        assertEquals(ArchiveFormat.ZIP, ArchiveFormat.fromFileName("Docs.ZIP").orElseThrow());
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.fromFileName("backup.tar.gz").orElseThrow());
        assertEquals(ArchiveFormat.TAR_GZ, ArchiveFormat.fromFileName("backup.tgz").orElseThrow());
        assertEquals(ArchiveFormat.RAR, ArchiveFormat.fromFileName("a.rar").orElseThrow());
        assertEquals(ArchiveFormat.ACE, ArchiveFormat.fromFileName("old.ace").orElseThrow());
    }

    @Test
    void unknownExtensionGivesEmpty() {
        assertTrue(ArchiveFormat.fromFileName("photo.jpg").isEmpty());
        assertTrue(ArchiveFormat.fromFileName("archive.gz").isEmpty());
    }
}
