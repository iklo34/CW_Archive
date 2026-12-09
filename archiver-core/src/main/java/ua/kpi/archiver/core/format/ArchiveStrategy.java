package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.engine.CreateOptions;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.ArchiveVolume;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

/** Стратегія роботи з архівом певного формату (патерн Strategy). */
public interface ArchiveStrategy {

    ArchiveFormat format();

    FormatCapabilities capabilities();

    Archive create(Path target, List<Path> sources, CreateOptions options,
                   ProgressListener listener, CancellationToken token) throws IOException;

    Archive list(Path path) throws IOException;

    void extract(Archive archive, Collection<String> entries, Path destination,
                 ProgressListener listener, CancellationToken token) throws IOException;

    void add(Archive archive, List<Path> sources, String targetFolder,
             ProgressListener listener, CancellationToken token) throws IOException;

    void delete(Archive archive, Collection<String> entries,
                ProgressListener listener, CancellationToken token) throws IOException;

    TestResult test(Archive archive, ProgressListener listener, CancellationToken token) throws IOException;

    void editMetadata(Archive archive, MetadataChange change, CancellationToken token) throws IOException;

    List<ArchiveVolume> split(Archive archive, long partSize, Path destination,
                              ProgressListener listener, CancellationToken token) throws IOException;

    void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token) throws IOException;
}
