package ua.kpi.archiver.core.engine;

import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.content.EntryVerifier;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

/**
 * Спільний інтерфейс рушіїв архівів (патерн Adapter).
 * Його реалізують адаптери бібліотеки Commons Compress і консольних утиліт.
 */
public interface ArchiveEngine {

    FolderEntry list(Path archive) throws IOException;

    void create(Path archive, List<Path> sources, CreateOptions options,
                ProgressListener listener, CancellationToken token) throws IOException;

    void extract(Path archive, Collection<String> entries, Path destination,
                 ProgressListener listener, CancellationToken token) throws IOException;

    void add(Path archive, Path output, List<Path> sources, String targetFolder, int compressionLevel,
             ProgressListener listener, CancellationToken token) throws IOException;

    void delete(Path archive, Path output, Collection<String> entries,
                ProgressListener listener, CancellationToken token) throws IOException;

    EntryVerifier openVerifier(Path archive, CancellationToken token) throws IOException;

    default String readComment(Path archive) throws IOException {
        return null;
    }

    void updateMetadata(Path archive, Path output, FolderEntry root, String comment,
                        CancellationToken token) throws IOException;

    List<Path> split(Path archive, Path destDir, long partSize,
                     ProgressListener listener, CancellationToken token) throws IOException;

    void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token) throws IOException;
}
