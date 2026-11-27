package ua.kpi.archiver.core.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class FolderEntryTest {

    private static FileEntry file(String path, long size) {
        return new FileEntry(path, size, size / 2, null, null, 0);
    }

    @Test
    void insertCreatesIntermediateFolders() {
        FolderEntry root = FolderEntry.root();
        root.insert(file("docs/2024/report.pdf", 100));
        root.insert(file("readme.txt", 10));

        assertEquals(2, root.getChildren().size());
        FolderEntry docs = (FolderEntry) root.getChild("docs").orElseThrow();
        FolderEntry year = (FolderEntry) docs.getChild("2024").orElseThrow();
        assertEquals("docs/2024", year.getRelativePath());
        assertEquals("report.pdf", year.getChildren().getFirst().getName());
    }

    @Test
    void explicitFolderUpdatesImplicitOne() {
        FolderEntry root = FolderEntry.root();
        root.insert(file("docs/a.txt", 1));
        LocalDateTime time = LocalDateTime.of(2024, 5, 1, 12, 0);
        root.insert(new FolderEntry("docs/", time, "rwxr-xr-x"));

        assertEquals(1, root.getChildren().size());
        FolderEntry docs = (FolderEntry) root.getChild("docs").orElseThrow();
        assertEquals(time, docs.getModifiedAt());
        assertEquals(1, docs.getChildren().size());
    }

    @Test
    void findAndRemove() {
        FolderEntry root = FolderEntry.root();
        root.insert(file("a/b/c.txt", 5));

        ArchiveEntry c = root.find("a\\b\\c.txt").orElseThrow();
        assertEquals("txt", ((FileEntry) c).getExtension());
        FolderEntry b = (FolderEntry) root.find("a/b").orElseThrow();
        assertTrue(b.remove(c));
        assertTrue(root.find("a/b/c.txt").isEmpty());
        assertSame(root, root.find("").orElseThrow());
    }

    @Test
    void normalizesPaths() {
        assertEquals("a/b", ArchiveEntry.normalize("\\a\\b\\"));
        assertEquals("", new FileEntry(".hidden", 0, 0, null, null, 0).getExtension());
    }
}
