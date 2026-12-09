package ua.kpi.archiver.core.content;

import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

/** Відвідувач дерева записів архіву (патерн Visitor). */
public interface ArchiveVisitor {

    void visitFile(FileEntry file);

    void visitFolder(FolderEntry folder);
}
