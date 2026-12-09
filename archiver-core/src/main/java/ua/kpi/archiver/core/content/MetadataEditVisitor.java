package ua.kpi.archiver.core.content;

import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public class MetadataEditVisitor implements ArchiveVisitor {

    private final Collection<String> selection;
    private final LocalDateTime modifiedAt;
    private final String attributes;
    private int changed;

    public MetadataEditVisitor(Collection<String> selection, LocalDateTime modifiedAt, String attributes) {
        if (attributes != null && !ArchiveEntry.isValidPosixAttributes(attributes)) {
            throw new IllegalArgumentException("Атрибути мають бути у вигляді rwxr-xr-x: " + attributes);
        }
        this.selection = List.copyOf(selection);
        this.modifiedAt = modifiedAt;
        this.attributes = attributes;
    }

    @Override
    public void visitFile(FileEntry file) {
        apply(file);
    }

    @Override
    public void visitFolder(FolderEntry folder) {
        if (!folder.getRelativePath().isEmpty()) {
            apply(folder);
        }
    }

    public int getChangedCount() {
        return changed;
    }

    private void apply(ArchiveEntry entry) {
        if (!ArchiveEntry.isSelected(selection, entry.getRelativePath())) {
            return;
        }
        if (modifiedAt != null) {
            entry.setModifiedAt(modifiedAt);
        }
        if (attributes != null) {
            entry.setAttributes(attributes);
        }
        changed++;
    }
}
