package ua.kpi.archiver.core.visitor;

import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

/** Збирає статистику розмірів: кількість файлів і папок, сумарний і стиснутий розмір. */
public class SizeStatisticsVisitor implements ArchiveVisitor {

    private int fileCount;
    private int folderCount;
    private long totalSize;
    private long totalCompressedSize;

    @Override
    public void visitFile(FileEntry file) {
        fileCount++;
        totalSize += file.getSize();
        totalCompressedSize += file.getCompressedSize();
    }

    @Override
    public void visitFolder(FolderEntry folder) {
        if (!folder.getRelativePath().isEmpty()) {
            folderCount++;
        }
    }

    public int getFileCount() {
        return fileCount;
    }

    public int getFolderCount() {
        return folderCount;
    }

    public long getTotalSize() {
        return totalSize;
    }

    public long getTotalCompressedSize() {
        return totalCompressedSize;
    }

    /** Ступінь стиснення у відсотках (частка заощадженого місця); 0 для порожнього архіву. */
    public double getCompressionRatio() {
        return totalSize == 0 ? 0 : 100.0 * (totalSize - totalCompressedSize) / totalSize;
    }
}
