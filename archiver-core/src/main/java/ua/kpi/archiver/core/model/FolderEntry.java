package ua.kpi.archiver.core.model;

import ua.kpi.archiver.core.content.ArchiveVisitor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/** Папка в дереві записів архіву (патерн Composite). */
public final class FolderEntry extends ArchiveEntry {

    private final List<ArchiveEntry> children = new ArrayList<>();

    public FolderEntry(String relativePath, LocalDateTime modifiedAt, String attributes) {
        super(relativePath, 0, 0, modifiedAt, attributes);
    }

    public static FolderEntry root() {
        return new FolderEntry("", null, null);
    }

    @Override
    public boolean isDirectory() {
        return true;
    }

    @Override
    public void accept(ArchiveVisitor visitor) {
        visitor.visitFolder(this);
        for (ArchiveEntry child : List.copyOf(children)) {
            child.accept(visitor);
        }
    }

    public List<ArchiveEntry> getChildren() {
        return Collections.unmodifiableList(children);
    }

    public void add(ArchiveEntry entry) {
        children.add(entry);
    }

    public boolean remove(ArchiveEntry entry) {
        return children.remove(entry);
    }

    public Optional<ArchiveEntry> getChild(String name) {
        return children.stream().filter(c -> c.getName().equals(name)).findFirst();
    }

    public void insert(ArchiveEntry entry) {
        String path = entry.getRelativePath();
        String prefix = getRelativePath().isEmpty() ? "" : getRelativePath() + "/";
        if (!path.startsWith(prefix) || path.length() == prefix.length()) {
            throw new IllegalArgumentException("Запис " + path + " не належить папці " + getRelativePath());
        }
        String rest = path.substring(prefix.length());
        int slash = rest.indexOf('/');
        if (slash >= 0) {
            String childName = rest.substring(0, slash);
            folder(childName).insert(entry);
            return;
        }
        Optional<ArchiveEntry> existing = getChild(rest);
        if (existing.isPresent() && existing.get() instanceof FolderEntry folder && entry instanceof FolderEntry) {
            folder.setModifiedAt(entry.getModifiedAt());
            folder.setAttributes(entry.getAttributes());
            return;
        }
        existing.ifPresent(children::remove);
        children.add(entry);
    }

    public Optional<ArchiveEntry> find(String relativePath) {
        String path = normalize(relativePath);
        if (path.equals(getRelativePath())) {
            return Optional.of(this);
        }
        for (ArchiveEntry child : children) {
            String childPath = child.getRelativePath();
            if (path.equals(childPath)) {
                return Optional.of(child);
            }
            if (child instanceof FolderEntry folder && path.startsWith(childPath + "/")) {
                return folder.find(path);
            }
        }
        return Optional.empty();
    }

    private FolderEntry folder(String childName) {
        Optional<ArchiveEntry> existing = getChild(childName);
        if (existing.isPresent() && existing.get() instanceof FolderEntry folder) {
            return folder;
        }
        String childPath = getRelativePath().isEmpty() ? childName : getRelativePath() + "/" + childName;
        FolderEntry folder = new FolderEntry(childPath, null, null);
        existing.ifPresent(children::remove);
        children.add(folder);
        return folder;
    }
}
