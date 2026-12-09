package ua.kpi.archiver.core.model;

import ua.kpi.archiver.core.content.ArchiveVisitor;

import java.time.LocalDateTime;
import java.util.Locale;

public final class FileEntry extends ArchiveEntry {

    public static final long NO_CRC = -1;

    private final long crc32;

    public FileEntry(String relativePath, long size, long compressedSize,
                     LocalDateTime modifiedAt, String attributes, long crc32) {
        super(relativePath, size, compressedSize, modifiedAt, attributes);
        this.crc32 = crc32;
    }

    @Override
    public boolean isDirectory() {
        return false;
    }

    @Override
    public void accept(ArchiveVisitor visitor) {
        visitor.visitFile(this);
    }

    public long getCrc32() {
        return crc32;
    }

    public String getExtension() {
        String name = getName();
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
