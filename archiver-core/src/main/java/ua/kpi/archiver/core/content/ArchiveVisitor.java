package ua.kpi.archiver.core.content;

import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;

/**
 * Відвідувач дерева записів архіву (Visitor).
 * Обхід виконують самі записи: папка спершу передається у {@link #visitFolder}, потім її дочірні записи.
 */
public interface ArchiveVisitor {

    void visitFile(FileEntry file);

    void visitFolder(FolderEntry folder);
}
