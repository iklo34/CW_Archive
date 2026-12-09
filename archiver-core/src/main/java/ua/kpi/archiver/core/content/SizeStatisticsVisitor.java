package ua.kpi.archiver.core.content;

import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

/** Збирає статистику розмірів: кількість файлів і папок, сумарний і стиснутий розмір. */
public class SizeStatisticsVisitor implements ArchiveVisitor {

    private int fileCount;
    private int folderCount;
    private long totalSize;
    private long totalCompressedSize;
    private boolean compressedSizeUnknown;

    @Override
    public void visitFile(FileEntry file) {
        fileCount++;
        totalSize += file.getSize();
        if (file.getCompressedSize() < 0) {
            compressedSizeUnknown = true;
        } else {
            totalCompressedSize += file.getCompressedSize();
        }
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

    /** Сумарний стиснутий розмір або {@link ArchiveEntry#UNKNOWN_SIZE}, якщо формат не зберігає його для записів. */
    public long getTotalCompressedSize() {
        return compressedSizeUnknown ? ArchiveEntry.UNKNOWN_SIZE : totalCompressedSize;
    }

    /**
     * Ступінь стиснення у відсотках (частка заощадженого місця); 0 для порожнього архіву,
     * -1, якщо стиснутий розмір записів невідомий.
     */
    public double getCompressionRatio() {
        if (compressedSizeUnknown) {
            return -1;
        }
        return totalSize == 0 ? 0 : 100.0 * (totalSize - totalCompressedSize) / totalSize;
    }
}
