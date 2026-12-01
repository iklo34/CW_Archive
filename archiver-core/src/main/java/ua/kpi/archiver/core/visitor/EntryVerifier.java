package ua.kpi.archiver.core.visitor;

import ua.kpi.archiver.core.model.FileEntry;

import java.io.Closeable;
import java.io.IOException;

/**
 * Перевіряє цілісність окремих записів архіву для {@link TestVisitor}.
 * Реалізацію надає адаптер формату: ZIP читає запис у потік і звіряє CRC,
 * .tar.gz і консольні утиліти перевіряють архів одним проходом і повертають збережений результат.
 */
public interface EntryVerifier extends Closeable {

    /** @return {@code null}, якщо запис цілий, інакше опис пошкодження */
    String verify(FileEntry entry) throws IOException;

    /** Помилка рівня всього архіву (обірваний файл, бракує тому) або {@code null}. */
    default String archiveError() {
        return null;
    }

    @Override
    default void close() throws IOException {
    }
}
