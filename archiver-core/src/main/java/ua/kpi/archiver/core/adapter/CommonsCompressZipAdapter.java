package ua.kpi.archiver.core.adapter;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.progress.ProgressTracker;
import ua.kpi.archiver.core.security.PathSanitizer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** Адаптер ZIP поверх Apache Commons Compress. */
public class CommonsCompressZipAdapter implements ArchiveEngine {

    @Override
    public FolderEntry list(Path archive) throws IOException {
        FolderEntry root = FolderEntry.root();
        try (ZipFile zip = open(archive)) {
            for (ZipArchiveEntry e : Collections.list(zip.getEntries())) {
                String attributes = EntrySupport.posixString(e.getUnixMode());
                if (e.isDirectory()) {
                    root.insert(new FolderEntry(e.getName(), EntrySupport.toLocal(e.getLastModifiedTime()), attributes));
                } else {
                    root.insert(new FileEntry(e.getName(), e.getSize(), e.getCompressedSize(),
                            EntrySupport.toLocal(e.getLastModifiedTime()), attributes,
                            e.getCrc() < 0 ? FileEntry.NO_CRC : e.getCrc()));
                }
            }
        }
        return root;
    }

    @Override
    public void create(Path archive, List<Path> sources, CreateOptions options,
                       ProgressListener listener, CancellationToken token) throws IOException {
        List<SourceFile> files = SourceFile.collect(sources);
        ProgressTracker tracker = new ProgressTracker(SourceFile.totalSize(files), listener, token);
        try (ZipArchiveOutputStream out = new ZipArchiveOutputStream(archive)) {
            out.setLevel(options.compressionLevel());
            if (options.comment() != null) {
                out.setComment(options.comment());
            }
            for (SourceFile file : files) {
                tracker.checkCancelled();
                String name = file.directory() ? file.entryName() + "/" : file.entryName();
                ZipArchiveEntry entry = out.createArchiveEntry(file.path(), name);
                out.putArchiveEntry(entry);
                if (!file.directory()) {
                    try (InputStream in = Files.newInputStream(file.path())) {
                        tracker.copy(in, out);
                    }
                }
                out.closeArchiveEntry();
            }
        }
    }

    @Override
    public void extract(Path archive, Collection<String> entries, Path destination,
                        ProgressListener listener, CancellationToken token) throws IOException {
        try (ZipFile zip = open(archive)) {
            List<ZipArchiveEntry> selected = Collections.list(zip.getEntries()).stream()
                    .filter(e -> EntrySupport.isSelected(entries, e.getName()))
                    .toList();
            long total = selected.stream().filter(e -> !e.isDirectory()).mapToLong(ZipArchiveEntry::getSize).sum();
            ProgressTracker tracker = new ProgressTracker(total, listener, token);
            for (ZipArchiveEntry e : selected) {
                tracker.checkCancelled();
                Path target = PathSanitizer.resolve(destination, e.getName());
                if (e.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (InputStream in = zip.getInputStream(e); OutputStream out = Files.newOutputStream(target)) {
                    tracker.copy(in, out);
                }
                if (e.getLastModifiedTime() != null) {
                    Files.setLastModifiedTime(target, e.getLastModifiedTime());
                }
            }
        }
    }

    private static ZipFile open(Path archive) throws IOException {
        return ZipFile.builder().setPath(archive).get();
    }
}
