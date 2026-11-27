package ua.kpi.archiver.core.adapter;

import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

/**
 * Спільний внутрішній інтерфейс роботи з архівами (ціль патерну Adapter).
 * Реалізації пристосовують до нього різні API: Commons Compress, {@code java.util.zip}, консольні утиліти.
 */
public interface ArchiveEngine {

    /** Читає зміст архіву у вигляді дерева записів. */
    FolderEntry list(Path archive) throws IOException;

    /**
     * Створює новий архів з файлів і папок. Кожне джерело потрапляє в корінь архіву під своїм іменем,
     * папки додаються рекурсивно.
     */
    void create(Path archive, List<Path> sources, CreateOptions options,
                ProgressListener listener, CancellationToken token) throws IOException;

    /**
     * Розпаковує записи в папку {@code destination}.
     *
     * @param entries шляхи записів або папок усередині архіву; порожня колекція означає весь архів
     */
    void extract(Path archive, Collection<String> entries, Path destination,
                 ProgressListener listener, CancellationToken token) throws IOException;
}
