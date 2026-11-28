package ua.kpi.archiver.core.adapter;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.progress.ProgressTracker;
import ua.kpi.archiver.core.security.PathSanitizer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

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

    @Override
    public void add(Path archive, Path output, List<Path> sources, String targetFolder, int compressionLevel,
                    ProgressListener listener, CancellationToken token) throws IOException {
        String prefix = ArchiveEntry.normalize(targetFolder);
        prefix = prefix.isEmpty() ? "" : prefix + "/";
        List<SourceFile> files = SourceFile.collect(sources);
        Set<String> newNames = new HashSet<>();
        for (SourceFile file : files) {
            newNames.add(prefix + file.entryName());
        }
        ProgressTracker tracker = new ProgressTracker(SourceFile.totalSize(files), listener, token);
        try (ZipFile zip = open(archive); ZipArchiveOutputStream out = new ZipArchiveOutputStream(output)) {
            copyComment(archive, out);
            out.setLevel(compressionLevel);
            zip.copyRawEntries(out, e -> !newNames.contains(ArchiveEntry.normalize(e.getName())));
            for (SourceFile file : files) {
                tracker.checkCancelled();
                String name = prefix + file.entryName() + (file.directory() ? "/" : "");
                out.putArchiveEntry(out.createArchiveEntry(file.path(), name));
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
    public void delete(Path archive, Path output, Collection<String> entries,
                       ProgressListener listener, CancellationToken token) throws IOException {
        token.throwIfCancelled();
        try (ZipFile zip = open(archive); ZipArchiveOutputStream out = new ZipArchiveOutputStream(output)) {
            copyComment(archive, out);
            zip.copyRawEntries(out, e -> !EntrySupport.isSelected(entries, e.getName()));
        }
        token.throwIfCancelled();
    }

    /** Коментар архіву ZIP або {@code null}. */
    static String readComment(Path archive) throws IOException {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(archive.toFile(), StandardCharsets.UTF_8)) {
            return zip.getComment();
        }
    }

    private static void copyComment(Path archive, ZipArchiveOutputStream out) throws IOException {
        String comment = readComment(archive);
        if (comment != null) {
            out.setComment(comment);
        }
    }

    private static ZipFile open(Path archive) throws IOException {
        return ZipFile.builder().setPath(archive).get();
    }
}
