package ua.kpi.archiver.core.adapter;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream;
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream;
import org.apache.commons.compress.compressors.gzip.GzipParameters;
import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.progress.ProgressTracker;
import ua.kpi.archiver.core.security.PathSanitizer;
import ua.kpi.archiver.core.split.VolumeSplitter;
import ua.kpi.archiver.core.visitor.EntryVerifier;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Адаптер .tar.gz поверх Apache Commons Compress.
 * Формат не має довільного доступу, тому зміна архіву — це потокове перепакування.
 */
public class CommonsCompressTarGzAdapter implements ArchiveEngine {

    @Override
    public FolderEntry list(Path archive) throws IOException {
        FolderEntry root = FolderEntry.root();
        try (TarArchiveInputStream tar = openTar(Files.newInputStream(archive))) {
            TarArchiveEntry e;
            while ((e = tar.getNextEntry()) != null) {
                String attributes = EntrySupport.posixString(e.getMode());
                if (e.isDirectory()) {
                    root.insert(new FolderEntry(e.getName(), EntrySupport.toLocal(e.getLastModifiedTime()), attributes));
                } else if (e.isFile()) {
                    root.insert(new FileEntry(e.getName(), e.getSize(), ArchiveEntry.UNKNOWN_SIZE,
                            EntrySupport.toLocal(e.getLastModifiedTime()), attributes, FileEntry.NO_CRC));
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
        try (TarArchiveOutputStream out = openTarOutput(archive, options.compressionLevel())) {
            writeSources(out, files, "", tracker);
        }
    }

    @Override
    public void extract(Path archive, Collection<String> entries, Path destination,
                        ProgressListener listener, CancellationToken token) throws IOException {
        ProgressTracker tracker = new ProgressTracker(Files.size(archive), listener, token);
        try (TarArchiveInputStream tar = openTar(tracker.counting(Files.newInputStream(archive)))) {
            TarArchiveEntry e;
            while ((e = tar.getNextEntry()) != null) {
                tracker.checkCancelled();
                if (!EntrySupport.isSelected(entries, e.getName())) {
                    continue;
                }
                Path target = PathSanitizer.resolve(destination, e.getName());
                if (e.isDirectory()) {
                    Files.createDirectories(target);
                } else if (e.isFile()) {
                    Files.createDirectories(target.getParent());
                    try (OutputStream out = Files.newOutputStream(target)) {
                        tracker.transfer(tar, out);
                    }
                    Files.setLastModifiedTime(target, e.getLastModifiedTime());
                }
                // Символьні та жорсткі посилання, пристрої пропускаються з міркувань безпеки.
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
        ProgressTracker tracker = new ProgressTracker(Files.size(archive) + SourceFile.totalSize(files), listener, token);
        try (TarArchiveOutputStream out = openTarOutput(output, compressionLevel)) {
            copyEntries(archive, out, name -> !newNames.contains(name), tracker);
            writeSources(out, files, prefix, tracker);
        }
    }

    @Override
    public void delete(Path archive, Path output, Collection<String> entries,
                       ProgressListener listener, CancellationToken token) throws IOException {
        ProgressTracker tracker = new ProgressTracker(Files.size(archive), listener, token);
        try (TarArchiveOutputStream out = openTarOutput(output, CreateOptions.DEFAULT_LEVEL)) {
            copyEntries(archive, out, name -> !EntrySupport.isSelected(entries, name), tracker);
        }
    }

    /**
     * У .tar.gz немає довільного доступу й CRC окремих записів, тому архів перевіряється одним проходом:
     * розпаковується в нікуди з перевіркою заголовків tar і контрольної суми gzip. Результати
     * зберігаються для кожного запису, а все після місця пошкодження вважається нечитабельним.
     */
    @Override
    public EntryVerifier openVerifier(Path archive, CancellationToken token) throws IOException {
        Map<String, String> problems = new HashMap<>();
        Set<String> readOk = new HashSet<>();
        String archiveError = null;
        try (InputStream raw = new BufferedInputStream(Files.newInputStream(archive));
             GzipCompressorInputStream gzip = new GzipCompressorInputStream(raw, true);
             TarArchiveInputStream tar = new TarArchiveInputStream(gzip)) {
            String current = null;
            try {
                TarArchiveEntry e;
                while ((e = tar.getNextEntry()) != null) {
                    token.throwIfCancelled();
                    current = ArchiveEntry.normalize(e.getName());
                    if (e.isFile()) {
                        long size = tar.transferTo(OutputStream.nullOutputStream());
                        if (size != e.getSize()) {
                            problems.put(current, "розмір не збігається: очікувано " + e.getSize() + ", прочитано " + size);
                            continue;
                        }
                    }
                    readOk.add(current);
                    current = null;
                }
                // Дочитування до кінця gzip-потоку перевіряє його CRC-32 і довжину.
                gzip.transferTo(OutputStream.nullOutputStream());
            } catch (IOException e) {
                String reason = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (current != null) {
                    problems.put(current, reason);
                }
                archiveError = "архів пошкоджено або обірвано: " + reason;
            }
        }
        String error = archiveError;
        return new EntryVerifier() {
            @Override
            public String verify(FileEntry entry) {
                String path = entry.getRelativePath();
                if (problems.containsKey(path)) {
                    return problems.get(path);
                }
                return readOk.contains(path) ? null : "запис недосяжний через пошкодження архіву";
            }

            @Override
            public String archiveError() {
                return error;
            }
        };
    }

    /** .tar.gz не має власних томів, тому файл ділиться на частини {@code .001}, {@code .002}… */
    @Override
    public List<Path> split(Path archive, Path destDir, long partSize,
                            ProgressListener listener, CancellationToken token) throws IOException {
        return VolumeSplitter.splitRaw(archive, destDir, partSize, listener, token);
    }

    @Override
    public void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token)
            throws IOException {
        VolumeSplitter.mergeRaw(anyVolume, output, listener, token);
    }

    /** Перепаковує архів з датами й правами з дерева {@code root}; коментарів .tar.gz не має. */
    @Override
    public void updateMetadata(Path archive, Path output, FolderEntry root, String comment,
                               CancellationToken token) throws IOException {
        try (TarArchiveInputStream tar = openTar(Files.newInputStream(archive));
             TarArchiveOutputStream out = openTarOutput(output, CreateOptions.DEFAULT_LEVEL)) {
            TarArchiveEntry e;
            while ((e = tar.getNextEntry()) != null) {
                token.throwIfCancelled();
                Optional<ArchiveEntry> model = root.find(ArchiveEntry.normalize(e.getName()));
                if (model.isPresent()) {
                    ArchiveEntry m = model.get();
                    if (m.getModifiedAt() != null) {
                        e.setModTime(EntrySupport.toFileTime(m.getModifiedAt()));
                    }
                    if (ArchiveEntry.isValidPosixAttributes(m.getAttributes())) {
                        e.setMode((e.getMode() & ~0777) | EntrySupport.parsePosix(m.getAttributes()));
                    }
                }
                out.putArchiveEntry(e);
                if (e.isFile()) {
                    tar.transferTo(out);
                }
                out.closeArchiveEntry();
            }
        }
    }

    /** Копіює записи старого архіву, для яких {@code keep} істинний; прогрес рахується за стиснутими байтами. */
    private static void copyEntries(Path archive, TarArchiveOutputStream out, Predicate<String> keep,
                                    ProgressTracker tracker) throws IOException {
        try (TarArchiveInputStream tar = openTar(tracker.counting(Files.newInputStream(archive)))) {
            TarArchiveEntry e;
            while ((e = tar.getNextEntry()) != null) {
                tracker.checkCancelled();
                if (!keep.test(ArchiveEntry.normalize(e.getName()))) {
                    continue;
                }
                out.putArchiveEntry(e);
                if (e.isFile()) {
                    tracker.transfer(tar, out);
                }
                out.closeArchiveEntry();
            }
        }
    }

    private static void writeSources(TarArchiveOutputStream out, List<SourceFile> files, String prefix,
                                     ProgressTracker tracker) throws IOException {
        for (SourceFile file : files) {
            tracker.checkCancelled();
            TarArchiveEntry entry = out.createArchiveEntry(file.path(), prefix + file.entryName());
            entry.setModTime(FileTime.from(Files.getLastModifiedTime(file.path()).toInstant()));
            out.putArchiveEntry(entry);
            if (!file.directory()) {
                try (InputStream in = Files.newInputStream(file.path())) {
                    tracker.copy(in, out);
                }
            }
            out.closeArchiveEntry();
        }
    }

    private static TarArchiveInputStream openTar(InputStream raw) throws IOException {
        try {
            return new TarArchiveInputStream(new GzipCompressorInputStream(new BufferedInputStream(raw), true));
        } catch (IOException e) {
            raw.close();
            throw e;
        }
    }

    private static TarArchiveOutputStream openTarOutput(Path file, int level) throws IOException {
        GzipParameters params = new GzipParameters();
        params.setCompressionLevel(level);
        OutputStream raw = new BufferedOutputStream(Files.newOutputStream(file));
        TarArchiveOutputStream out = new TarArchiveOutputStream(new GzipCompressorOutputStream(raw, params), "UTF-8");
        out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX);
        out.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX);
        out.setAddPaxHeadersForNonAsciiNames(true);
        return out;
    }
}
