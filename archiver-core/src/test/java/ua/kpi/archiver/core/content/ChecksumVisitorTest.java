package ua.kpi.archiver.core.content;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChecksumVisitorTest {

    @Test
    void buildsSfvAndFindsMismatches() {
        FolderEntry root = FolderEntry.root();
        root.insert(new FileEntry("a.txt", 1, 1, null, null, 0xCBF43926L));
        root.insert(new FileEntry("dir/b.bin", 1, 1, null, null, 0x1L));
        root.insert(new FileEntry("dir/c.tar", 1, 1, null, null, FileEntry.NO_CRC));

        ChecksumVisitor visitor = new ChecksumVisitor();
        root.accept(visitor);

        assertEquals("a.txt CBF43926\ndir/b.bin 00000001\n", visitor.toSfv());
        assertEquals(1, visitor.getWithoutChecksumCount());
        assertEquals(List.of("dir/b.bin", "missing.txt"),
                visitor.mismatches(Map.of("a.txt", 0xCBF43926L, "dir/b.bin", 0x2L, "missing.txt", 0x3L))
                        .stream().sorted().toList());
    }

    @Test
    void metadataVisitorChangesOnlySelection() {
        FolderEntry root = FolderEntry.root();
        root.insert(new FileEntry("x/a.txt", 1, 1, null, "rw-r--r--", 0));
        root.insert(new FileEntry("y.txt", 1, 1, null, "rw-r--r--", 0));

        MetadataEditVisitor visitor = new MetadataEditVisitor(List.of("x"), null, "rwx------");
        root.accept(visitor);

        assertEquals(2, visitor.getChangedCount(), "папка x і файл у ній");
        assertEquals("rwx------", root.find("x/a.txt").orElseThrow().getAttributes());
        assertEquals("rw-r--r--", root.find("y.txt").orElseThrow().getAttributes());
    }
}
