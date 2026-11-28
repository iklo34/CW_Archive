package ua.kpi.archiver.core.format;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Запис через тимчасовий файл: результат з'являється на місці {@code target} лише після успішної операції,
 * а оригінал не пошкоджується у разі помилки чи скасування.
 */
final class TempFileWriter {

    @FunctionalInterface
    interface Writer {
        void write(Path temp) throws IOException;
    }

    private TempFileWriter() {
    }

    static void write(Path target, Writer writer) throws IOException {
        Path dir = target.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        // Ім'я закінчується іменем цілі, щоб утиліти бачили правильне розширення.
        Path temp = Files.createTempFile(dir, ".archiver-", "-" + target.getFileName());
        Files.delete(temp);
        try {
            writer.write(temp);
            move(temp, target);
        } catch (IOException | RuntimeException | Error e) {
            Files.deleteIfExists(temp);
            throw e;
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
