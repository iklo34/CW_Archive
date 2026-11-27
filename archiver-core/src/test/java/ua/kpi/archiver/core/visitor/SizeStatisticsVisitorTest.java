package ua.kpi.archiver.core.visitor;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SizeStatisticsVisitorTest {

    private static FileEntry file(String path, long size, long compressed) {
        return new FileEntry(path, size, compressed, null, null, 0);
    }

    @Test
    void collectsSizesOverWholeTree() {
        Archive archive = new Archive(Path.of("test.zip"), ArchiveFormat.ZIP);
        archive.getRoot().insert(file("a.txt", 1000, 400));
        archive.getRoot().insert(file("docs/b.txt", 3000, 1600));
        archive.getRoot().insert(file("docs/img/c.png", 0, 0));

        SizeStatisticsVisitor stats = new SizeStatisticsVisitor();
        archive.accept(stats);

        assertEquals(3, stats.getFileCount());
        assertEquals(2, stats.getFolderCount());
        assertEquals(4000, stats.getTotalSize());
        assertEquals(2000, stats.getTotalCompressedSize());
        assertEquals(50.0, stats.getCompressionRatio(), 1e-9);
    }

    @Test
    void emptyArchiveHasZeroRatio() {
        SizeStatisticsVisitor stats = new SizeStatisticsVisitor();
        FolderEntry.root().accept(stats);
        assertEquals(0, stats.getFileCount());
        assertEquals(0, stats.getFolderCount());
        assertEquals(0.0, stats.getCompressionRatio());
    }

    @Test
    void foldersAreVisitedBeforeTheirChildren() {
        FolderEntry root = FolderEntry.root();
        root.insert(file("x/y.txt", 1, 1));
        List<String> order = new ArrayList<>();
        root.accept(new ArchiveVisitor() {
            @Override
            public void visitFile(FileEntry f) {
                order.add(f.getRelativePath());
            }

            @Override
            public void visitFolder(FolderEntry f) {
                order.add(f.getRelativePath() + "/");
            }
        });
        assertEquals(List.of("/", "x/", "x/y.txt"), order);
    }
}
