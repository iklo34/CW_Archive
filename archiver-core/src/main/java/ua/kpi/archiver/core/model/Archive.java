package ua.kpi.archiver.core.model;

import ua.kpi.archiver.core.content.ArchiveVisitor;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Архів як об'єкт предметної області. Метадані зберігаються в БД,
 * а дерево записів читається з файлу і в БД не потрапляє.
 */
public class Archive {

    private Long id;
    private String name;
    private Path path;
    private ArchiveFormat format;
    private long size;
    private int compressionLevel;
    private String comment;
    private boolean multiVolume;
    private LocalDateTime createdAt;
    private LocalDateTime modifiedAt;
    private FolderEntry root = FolderEntry.root();

    public Archive(Path path, ArchiveFormat format) {
        setPath(path);
        this.format = Objects.requireNonNull(format, "format");
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public Path getPath() {
        return path;
    }

    /** Змінює шлях; ім'я архіву береться з імені файлу. */
    public void setPath(Path path) {
        this.path = Objects.requireNonNull(path, "path");
        this.name = path.getFileName().toString();
    }

    public ArchiveFormat getFormat() {
        return format;
    }

    public void setFormat(ArchiveFormat format) {
        this.format = Objects.requireNonNull(format, "format");
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }

    public int getCompressionLevel() {
        return compressionLevel;
    }

    public void setCompressionLevel(int compressionLevel) {
        this.compressionLevel = compressionLevel;
    }

    public String getComment() {
        return comment;
    }

    public void setComment(String comment) {
        this.comment = comment;
    }

    public boolean isMultiVolume() {
        return multiVolume;
    }

    public void setMultiVolume(boolean multiVolume) {
        this.multiVolume = multiVolume;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getModifiedAt() {
        return modifiedAt;
    }

    public void setModifiedAt(LocalDateTime modifiedAt) {
        this.modifiedAt = modifiedAt;
    }

    /** Корінь дерева записів. */
    public FolderEntry getRoot() {
        return root;
    }

    public void setRoot(FolderEntry root) {
        this.root = Objects.requireNonNull(root, "root");
    }

    /** Записи верхнього рівня архіву. */
    public List<ArchiveEntry> getEntries() {
        return root.getChildren();
    }

    /** Обходить усе дерево записів відвідувачем. */
    public void accept(ArchiveVisitor visitor) {
        root.accept(visitor);
    }

    @Override
    public String toString() {
        return name + " (" + format.displayName() + ")";
    }
}
