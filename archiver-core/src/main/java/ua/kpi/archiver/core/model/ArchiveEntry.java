package ua.kpi.archiver.core.model;

import ua.kpi.archiver.core.content.ArchiveVisitor;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Objects;

public abstract sealed class ArchiveEntry permits FileEntry, FolderEntry {

    public static final long UNKNOWN_SIZE = -1;

    private final String name;
    private final String relativePath;
    private final long size;
    private final long compressedSize;
    private LocalDateTime modifiedAt;
    private String attributes;

    protected ArchiveEntry(String relativePath, long size, long compressedSize,
                           LocalDateTime modifiedAt, String attributes) {
        this.relativePath = normalize(Objects.requireNonNull(relativePath, "relativePath"));
        this.name = this.relativePath.substring(this.relativePath.lastIndexOf('/') + 1);
        this.size = size;
        this.compressedSize = compressedSize;
        this.modifiedAt = modifiedAt;
        this.attributes = attributes;
    }

    public static String normalize(String path) {
        String p = path.replace('\\', '/');
        int start = 0;
        int end = p.length();
        while (start < end && p.charAt(start) == '/') {
            start++;
        }
        while (end > start && p.charAt(end - 1) == '/') {
            end--;
        }
        return p.substring(start, end);
    }

    public static boolean isSelected(Collection<String> selection, String entryPath) {
        if (selection.isEmpty()) {
            return true;
        }
        String path = normalize(entryPath);
        for (String selected : selection) {
            String s = normalize(selected);
            if (path.equals(s) || path.startsWith(s + "/")) {
                return true;
            }
        }
        return false;
    }

    public static boolean isValidPosixAttributes(String attributes) {
        return attributes != null && attributes.matches("[r-][w-][x-][r-][w-][x-][r-][w-][x-]");
    }

    public abstract boolean isDirectory();

    public abstract void accept(ArchiveVisitor visitor);

    public String getName() {
        return name;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public long getSize() {
        return size;
    }

    public long getCompressedSize() {
        return compressedSize;
    }

    public LocalDateTime getModifiedAt() {
        return modifiedAt;
    }

    public void setModifiedAt(LocalDateTime modifiedAt) {
        this.modifiedAt = modifiedAt;
    }

    public String getAttributes() {
        return attributes;
    }

    public void setAttributes(String attributes) {
        this.attributes = attributes;
    }

    @Override
    public String toString() {
        return relativePath;
    }
}
