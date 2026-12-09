package ua.kpi.archiver.core.split;

import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.progress.ProgressTracker;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

public final class VolumeSplitter {

    public static final long MIN_PART_SIZE = 64 * 1024;
    public static final long MAX_ZIP_PART_SIZE = 0xFFFFFFFFL;

    private static final Pattern RAW_PART = Pattern.compile("^(.+)\\.(\\d{3})$");
    private static final Pattern RAR_PART = Pattern.compile("^(.+)\\.part(\\d+)\\.rar$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ZIP_PART = Pattern.compile("^(.+)\\.z(\\d{2,})$", Pattern.CASE_INSENSITIVE);
    private static final int BUFFER_SIZE = 64 * 1024;

    private VolumeSplitter() {
    }

    public static void checkPartSize(long partSize) {
        if (partSize < MIN_PART_SIZE) {
            throw new IllegalArgumentException("Розмір частини має бути не менше 64 КБ");
        }
    }

    public static List<Path> splitRaw(Path file, Path destDir, long partSize,
                                      ProgressListener listener, CancellationToken token) throws IOException {
        checkPartSize(partSize);
        Files.createDirectories(destDir);
        List<Path> parts = new ArrayList<>();
        ProgressTracker tracker = new ProgressTracker(Files.size(file), listener, token);
        String name = file.getFileName().toString();
        byte[] buffer = new byte[BUFFER_SIZE];
        try (InputStream in = Files.newInputStream(file)) {
            int read = in.read(buffer);
            while (read != -1) {
                Path part = destDir.resolve(String.format("%s.%03d", name, parts.size() + 1));
                parts.add(part);
                long written = 0;
                try (OutputStream out = Files.newOutputStream(part)) {
                    while (read != -1 && written < partSize) {
                        tracker.checkCancelled();
                        int chunk = (int) Math.min(read, partSize - written);
                        out.write(buffer, 0, chunk);
                        written += chunk;
                        tracker.advance(chunk);
                        if (chunk < read) {
                            System.arraycopy(buffer, chunk, buffer, 0, read - chunk);
                            read -= chunk;
                        } else {
                            read = in.read(buffer);
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            deleteAll(parts);
            throw e;
        }
        return parts;
    }

    public static void mergeRaw(Path anyPart, Path output, ProgressListener listener, CancellationToken token)
            throws IOException {
        List<Path> parts = rawParts(anyPart);
        long total = 0;
        for (Path part : parts) {
            total += Files.size(part);
        }
        ProgressTracker tracker = new ProgressTracker(total, listener, token);
        try (OutputStream out = Files.newOutputStream(output)) {
            for (Path part : parts) {
                try (InputStream in = Files.newInputStream(part)) {
                    tracker.copy(in, out);
                }
            }
        }
    }

    public static List<Path> rawParts(Path anyPart) throws IOException {
        Matcher m = RAW_PART.matcher(anyPart.getFileName().toString());
        if (!m.matches()) {
            throw new IllegalArgumentException("Не є частиною формату .001: " + anyPart.getFileName());
        }
        List<Path> parts = new ArrayList<>();
        for (int i = 1; ; i++) {
            Path part = anyPart.resolveSibling(String.format("%s.%03d", m.group(1), i));
            if (!Files.exists(part)) {
                break;
            }
            parts.add(part);
        }
        if (parts.isEmpty()) {
            throw new IOException("Не знайдено першої частини " + m.group(1) + ".001");
        }
        return parts;
    }

    public static boolean isRawPart(Path file) {
        return RAW_PART.matcher(file.getFileName().toString()).matches();
    }

    public static String mergedName(Path anyVolume) {
        String name = anyVolume.getFileName().toString();
        Matcher m;
        if ((m = RAW_PART.matcher(name)).matches()) {
            return m.group(1);
        }
        if ((m = RAR_PART.matcher(name)).matches()) {
            return m.group(1) + ".rar";
        }
        if ((m = ZIP_PART.matcher(name)).matches()) {
            return m.group(1) + ".zip";
        }
        return name;
    }

    public static void checkNoVolumes(Path archive, Path destDir) throws IOException {
        if (!Files.isDirectory(destDir)) {
            return;
        }
        String name = archive.getFileName().toString();
        try (Stream<Path> files = Files.list(destDir)) {
            for (Path file : files.toList()) {
                if (mergedName(file).equalsIgnoreCase(name) && !Files.isSameFile(file, archive)) {
                    throw new FileAlreadyExistsException(file.toString());
                }
            }
        }
    }

    public static Optional<ArchiveFormat> formatOf(Path volume) {
        return ArchiveFormat.fromFileName(mergedName(volume));
    }

    public static List<Path> listVolumes(Path dir, Pattern pattern) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> pattern.matcher(p.getFileName().toString()).matches())
                    .sorted(Comparator.comparing(p -> volumeNumber(p, pattern)))
                    .toList();
        }
    }

    private static long volumeNumber(Path p, Pattern pattern) {
        Matcher m = pattern.matcher(p.getFileName().toString());
        return m.matches() && m.groupCount() >= 1 && m.group(1) != null ? Long.parseLong(m.group(1)) : Long.MAX_VALUE;
    }

    public static void deleteAll(List<Path> files) {
        for (Path file : files) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
            }
        }
    }
}
