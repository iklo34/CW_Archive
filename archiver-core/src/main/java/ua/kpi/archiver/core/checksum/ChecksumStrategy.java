package ua.kpi.archiver.core.checksum;

import ua.kpi.archiver.core.model.ChecksumAlgorithm;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Алгоритм обчислення контрольної суми (патерн Strategy). */
public interface ChecksumStrategy {

    int BUFFER_SIZE = 64 * 1024;

    ChecksumAlgorithm algorithm();

    String compute(InputStream in) throws IOException;

    default String compute(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return compute(in);
        }
    }

    default boolean matches(String expected, String actual) {
        return expected != null && actual != null
                && expected.strip().toLowerCase(Locale.ROOT).equals(actual.strip().toLowerCase(Locale.ROOT));
    }

    static ChecksumStrategy of(ChecksumAlgorithm algorithm) {
        return switch (algorithm) {
            case CRC32 -> new Crc32Strategy();
            case MD5 -> new Md5Strategy();
            case SHA256 -> new Sha256Strategy();
        };
    }
}
