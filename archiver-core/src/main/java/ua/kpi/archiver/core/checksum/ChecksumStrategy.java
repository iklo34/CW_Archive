package ua.kpi.archiver.core.checksum;

import ua.kpi.archiver.core.model.ChecksumAlgorithm;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Алгоритм обчислення контрольної суми (Strategy).
 * Дані читаються потоково, тому розмір файлу не обмежений обсягом пам'яті.
 */
public interface ChecksumStrategy {

    int BUFFER_SIZE = 64 * 1024;

    ChecksumAlgorithm algorithm();

    /** Обчислює контрольну суму потоку і повертає її в нижньому регістрі hex. Потік не закривається. */
    String compute(InputStream in) throws IOException;

    default String compute(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return compute(in);
        }
    }

    /** Порівнює значення з еталоном без урахування регістру та пробілів по краях. */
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
