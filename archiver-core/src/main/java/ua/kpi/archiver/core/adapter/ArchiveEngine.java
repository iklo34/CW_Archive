package ua.kpi.archiver.core.adapter;

import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.visitor.EntryVerifier;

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

    /**
     * Записує в {@code output} копію архіву з доданими файлами й папками.
     * Записи з однаковими іменами замінюються новими. Оригінал {@code archive} не змінюється.
     *
     * @param targetFolder папка всередині архіву, куди потрапляють джерела; порожній рядок — корінь
     */
    void add(Path archive, Path output, List<Path> sources, String targetFolder, int compressionLevel,
             ProgressListener listener, CancellationToken token) throws IOException;

    /**
     * Записує в {@code output} копію архіву без указаних записів (папки видаляються разом із вмістом).
     * Оригінал {@code archive} не змінюється.
     */
    void delete(Path archive, Path output, Collection<String> entries,
                ProgressListener listener, CancellationToken token) throws IOException;

    /**
     * Готує перевірку цілісності записів для {@code TestVisitor}. Дані не записуються на диск.
     *
     * @throws IOException якщо архів неможливо навіть відкрити для перевірки
     */
    EntryVerifier openVerifier(Path archive, CancellationToken token) throws IOException;

    /** Коментар архіву або {@code null}, якщо його немає чи формат коментарів не має. */
    default String readComment(Path archive) throws IOException {
        return null;
    }

    /**
     * Записує в {@code output} копію архіву з метаданими з дерева {@code root} (дати, атрибути)
     * і коментарем {@code comment} ({@code null} або порожній рядок — без коментаря).
     * Дані записів не перепаковуються там, де формат це дозволяє.
     */
    void updateMetadata(Path archive, Path output, FolderEntry root, String comment,
                        CancellationToken token) throws IOException;

    /**
     * Ділить архів на томи розміром не більше {@code partSize} у папці {@code destDir}.
     * Якщо операція не вдалася, створені томи видаляються.
     *
     * @return томи в порядку номерів
     */
    List<Path> split(Path archive, Path destDir, long partSize,
                     ProgressListener listener, CancellationToken token) throws IOException;

    /** Об'єднує томи (за будь-яким із них) в один архів {@code output}. */
    void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token) throws IOException;
}
