package ua.kpi.archiver.core.adapter;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.commons.compress.archivers.zip.ZipSplitReadOnlySeekableByteChannel;
import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.progress.ProgressTracker;
import ua.kpi.archiver.core.security.PasswordVault;
import ua.kpi.archiver.core.security.PathSanitizer;
import ua.kpi.archiver.core.split.VolumeSplitter;
import ua.kpi.archiver.core.visitor.EntryVerifier;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

/** Адаптер ZIP поверх Apache Commons Compress; зашифровані записи читає {@link ZipDecryptor}. */
public class CommonsCompressZipAdapter implements ArchiveEngine {

    /** Код методу стиснення, яким позначено записи, зашифровані AES. */
    private static final int AES_METHOD = 99;

    private final PasswordVault passwords;

    public CommonsCompressZipAdapter(PasswordVault passwords) {
        this.passwords = passwords;
    }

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
            try (ZipDecryptor decryptor = ZipDecryptor.openIfNeeded(archive, selected, passwords)) {
                for (ZipArchiveEntry e : selected) {
                    tracker.checkCancelled();
                    Path target = PathSanitizer.resolve(destination, e.getName());
                    if (e.isDirectory()) {
                        Files.createDirectories(target);
                        continue;
                    }
                    Files.createDirectories(target.getParent());
                    try (InputStream in = openEntry(zip, decryptor, e);
                         OutputStream out = Files.newOutputStream(target)) {
                        tracker.copy(in, out);
                    } catch (IOException ex) {
                        onReadError(decryptor);
                        throw ex;
                    }
                    if (e.getLastModifiedTime() != null) {
                        Files.setLastModifiedTime(target, e.getLastModifiedTime());
                    }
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
            requireNotEncrypted(zip);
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
            requireNotEncrypted(zip);
            copyComment(archive, out);
            zip.copyRawEntries(out, e -> !EntrySupport.isSelected(entries, e.getName()));
        }
        token.throwIfCancelled();
    }

    @Override
    public EntryVerifier openVerifier(Path archive, CancellationToken token) throws IOException {
        ZipFile zip = open(archive);
        ZipDecryptor decryptor;
        try {
            decryptor = ZipDecryptor.openIfNeeded(archive, Collections.list(zip.getEntries()), passwords);
        } catch (IOException | RuntimeException e) {
            zip.close();
            throw e;
        }
        Map<String, ZipArchiveEntry> byPath = new HashMap<>();
        for (ZipArchiveEntry e : Collections.list(zip.getEntries())) {
            byPath.put(ArchiveEntry.normalize(e.getName()), e);
        }
        return new EntryVerifier() {
            @Override
            public String verify(FileEntry entry) throws IOException {
                ZipArchiveEntry e = byPath.get(entry.getRelativePath());
                if (e == null) {
                    return "запис не знайдено в центральному каталозі";
                }
                if (!ZipDecryptor.isEncrypted(e) && !zip.canReadEntryData(e)) {
                    return "непідтримуваний метод стиснення";
                }
                CRC32 crc = new CRC32();
                long size = 0;
                byte[] buffer = new byte[64 * 1024];
                try (InputStream in = openEntry(zip, decryptor, e)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        token.throwIfCancelled();
                        crc.update(buffer, 0, read);
                        size += read;
                    }
                } catch (IOException ex) {
                    onReadError(decryptor);
                    throw ex;
                }
                if (e.getSize() >= 0 && size != e.getSize()) {
                    return "розмір не збігається: очікувано " + e.getSize() + ", прочитано " + size;
                }
                // AES (AE-2) не зберігає CRC: цілісність уже перевірив код автентифікації під час читання.
                if (e.getMethod() != AES_METHOD && e.getCrc() >= 0 && crc.getValue() != e.getCrc()) {
                    return String.format("CRC-32 не збігається: очікувано %08X, обчислено %08X", e.getCrc(), crc.getValue());
                }
                return null;
            }

            @Override
            public void close() throws IOException {
                try (zip) {
                    if (decryptor != null) {
                        decryptor.close();
                    }
                }
            }
        };
    }

    /** Коментар читає Zip4j: Commons Compress його не надає, а {@code java.util.zip} відкидає зашифровані архіви. */
    @Override
    public String readComment(Path archive) throws IOException {
        try (net.lingala.zip4j.ZipFile zip = new net.lingala.zip4j.ZipFile(archive.toFile())) {
            zip.setCharset(StandardCharsets.UTF_8);
            String comment = zip.getComment();
            return comment == null || comment.isEmpty() ? null : comment;
        }
    }

    /** Переписує центральний каталог з новими датами, правами й коментарем; стиснуті дані копіюються як є. */
    @Override
    public void updateMetadata(Path archive, Path output, FolderEntry root, String comment,
                               CancellationToken token) throws IOException {
        try (ZipFile zip = open(archive); ZipArchiveOutputStream out = new ZipArchiveOutputStream(output)) {
            requireNotEncrypted(zip);
            if (comment != null && !comment.isEmpty()) {
                out.setComment(comment);
            }
            for (ZipArchiveEntry e : Collections.list(zip.getEntries())) {
                token.throwIfCancelled();
                ZipArchiveEntry copy = new ZipArchiveEntry(e);
                Optional<ArchiveEntry> model = root.find(ArchiveEntry.normalize(e.getName()));
                if (model.isPresent()) {
                    ArchiveEntry m = model.get();
                    if (m.getModifiedAt() != null) {
                        copy.setLastModifiedTime(EntrySupport.toFileTime(m.getModifiedAt()));
                    }
                    String attrs = m.getAttributes();
                    if (ArchiveEntry.isValidPosixAttributes(attrs)
                            && !attrs.equals(EntrySupport.posixString(e.getUnixMode()))) {
                        int type = e.isDirectory() ? 0040000 : 0100000;
                        copy.setUnixMode(type | EntrySupport.parsePosix(attrs));
                    }
                }
                try (InputStream raw = zip.getRawInputStream(e)) {
                    out.addRawArchiveEntry(copy, raw);
                }
            }
        }
    }

    /** Штатні томи ZIP: {@code ім'я.z01}, {@code .z02}…, останній — {@code ім'я.zip}. */
    @Override
    public List<Path> split(Path archive, Path destDir, long partSize,
                            ProgressListener listener, CancellationToken token) throws IOException {
        VolumeSplitter.checkPartSize(partSize);
        if (partSize > VolumeSplitter.MAX_ZIP_PART_SIZE) {
            throw new IllegalArgumentException("Том ZIP не може перевищувати 4 ГБ");
        }
        Files.createDirectories(destDir);
        Path target = destDir.resolve(archive.getFileName());
        if (Files.exists(target) && Files.isSameFile(target, archive)) {
            throw new IllegalArgumentException("Оберіть для томів іншу папку, ніж папка архіву");
        }
        Pattern volumes = Pattern.compile(
                Pattern.quote(EntrySupport.baseName(target, ".zip")) + "\\.(?:z(\\d{2,})|zip)", Pattern.CASE_INSENSITIVE);
        ProgressTracker tracker = new ProgressTracker(Files.size(archive), listener, token);
        try (ZipFile zip = open(archive); ZipArchiveOutputStream out = new ZipArchiveOutputStream(target, partSize)) {
            copyComment(archive, out);
            copyRaw(zip, out, tracker);
        } catch (IOException | RuntimeException e) {
            VolumeSplitter.deleteAll(VolumeSplitter.listVolumes(destDir, volumes));
            throw e;
        }
        return VolumeSplitter.listVolumes(destDir, volumes);
    }

    @Override
    public void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token)
            throws IOException {
        Path last = anyVolume.resolveSibling(VolumeSplitter.mergedName(anyVolume));
        if (!Files.exists(last)) {
            throw new IOException("Бракує останнього тому " + last.getFileName());
        }
        try (SeekableByteChannel channel = ZipSplitReadOnlySeekableByteChannel.buildFromLastSplitSegment(last);
             ZipFile zip = ZipFile.builder().setSeekableByteChannel(channel).get();
             ZipArchiveOutputStream out = new ZipArchiveOutputStream(output)) {
            copyRaw(zip, out, new ProgressTracker(channel.size(), listener, token));
        }
    }

    private static void copyRaw(ZipFile zip, ZipArchiveOutputStream out, ProgressTracker tracker) throws IOException {
        requireNotEncrypted(zip);
        for (ZipArchiveEntry e : Collections.list(zip.getEntries())) {
            tracker.checkCancelled();
            try (InputStream raw = zip.getRawInputStream(e)) {
                out.addRawArchiveEntry(new ZipArchiveEntry(e), raw);
            }
            tracker.advance(e.getCompressedSize());
        }
    }

    private void copyComment(Path archive, ZipArchiveOutputStream out) throws IOException {
        String comment = readComment(archive);
        if (comment != null) {
            out.setComment(comment);
        }
    }

    private static InputStream openEntry(ZipFile zip, ZipDecryptor decryptor, ZipArchiveEntry e) throws IOException {
        return ZipDecryptor.isEncrypted(e) ? decryptor.open(e) : zip.getInputStream(e);
    }

    private static void onReadError(ZipDecryptor decryptor) {
        if (decryptor != null) {
            decryptor.forgetPassword();
        }
    }

    /** Commons Compress скидає ознаку шифрування під час копіювання, тож перезапис зіпсував би записи. */
    private static void requireNotEncrypted(ZipFile zip) throws IOException {
        if (Collections.list(zip.getEntries()).stream().anyMatch(ZipDecryptor::isEncrypted)) {
            throw new IOException("Зміна, розбиття й об'єднання запаролених архівів ZIP не підтримуються");
        }
    }

    private static ZipFile open(Path archive) throws IOException {
        return ZipFile.builder().setPath(archive).get();
    }
}
