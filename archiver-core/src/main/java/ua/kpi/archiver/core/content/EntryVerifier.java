package ua.kpi.archiver.core.content;

import ua.kpi.archiver.core.model.FileEntry;

import java.io.Closeable;
import java.io.IOException;

public interface EntryVerifier extends Closeable {

    String verify(FileEntry entry) throws IOException;

    default String archiveError() {
        return null;
    }

    @Override
    default void close() throws IOException {
    }
}
