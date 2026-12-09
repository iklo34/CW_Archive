package ua.kpi.archiver.core.model;

import ua.kpi.archiver.core.content.ArchiveVisitor;

import java.time.LocalDateTime;
import java.util.Locale;

/** Файл в архіві. */
public final class FileEntry extends ArchiveEntry {

    /** Значення CRC-32, якщо формат його не зберігає. */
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

    /** CRC-32 з заголовка архіву або {@link #NO_CRC}. */
    public long getCrc32() {
        return crc32;
    }

    /** Розширення без крапки в нижньому регістрі; порожній рядок, якщо його немає. */
    public String getExtension() {
        String name = getName();
        int dot = name.lastIndexOf('.');
        return dot <= 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
