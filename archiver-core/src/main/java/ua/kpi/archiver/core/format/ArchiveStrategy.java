package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.ArchiveVolume;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;

/**
 * Операції над архівом конкретного формату (Strategy).
 * Фасад працює лише з цим інтерфейсом і не знає, який формат перед ним.
 */
public interface ArchiveStrategy {

    ArchiveFormat format();

    FormatCapabilities capabilities();

    /**
     * Створює архів. Запис іде в тимчасовий файл, який замінює {@code target} лише після успіху;
     * у разі помилки чи скасування тимчасовий файл видаляється.
     *
     * @return створений архів з прочитаним деревом записів
     */
    Archive create(Path target, List<Path> sources, CreateOptions options,
                   ProgressListener listener, CancellationToken token) throws IOException;

    /** Читає архів: метадані файлу та дерево записів. */
    Archive list(Path path) throws IOException;

    /**
     * Розпаковує записи архіву.
     *
     * @param entries шляхи записів або папок; порожня колекція — увесь архів
     */
    void extract(Archive archive, Collection<String> entries, Path destination,
                 ProgressListener listener, CancellationToken token) throws IOException;

    /**
     * Додає файли й папки в архів (через тимчасовий файл) і оновлює дерево записів {@code archive}.
     *
     * @param targetFolder папка всередині архіву; порожній рядок — корінь
     */
    void add(Archive archive, List<Path> sources, String targetFolder,
             ProgressListener listener, CancellationToken token) throws IOException;

    /** Видаляє записи з архіву (через тимчасовий файл) і оновлює дерево записів {@code archive}. */
    void delete(Archive archive, Collection<String> entries,
                ProgressListener listener, CancellationToken token) throws IOException;

    /**
     * Тестує архів на пошкодження без запису даних на диск.
     * Помилки відкриття (не архів, невірний пароль, бракує тому) повертаються як результат зі статусом ERROR.
     */
    TestResult test(Archive archive, ProgressListener listener, CancellationToken token) throws IOException;

    /**
     * Редагує коментар архіву та/або дати й атрибути записів (через тимчасовий файл).
     *
     * @throws UnsupportedOperationException якщо формат не підтримує потрібну зміну
     */
    void editMetadata(Archive archive, MetadataChange change, CancellationToken token) throws IOException;

    /**
     * Ділить архів на частини не більше {@code partSize} байтів у папці {@code destination}:
     * ZIP і RAR — штатними томами, інші формати — на {@code .001}, {@code .002}…
     * Для кожної частини обчислюється SHA-256. Якщо операція не вдалася, частини видаляються.
     */
    List<ArchiveVolume> split(Archive archive, long partSize, Path destination,
                              ProgressListener listener, CancellationToken token) throws IOException;

    /** Об'єднує частини (за будь-якою з них) в один архів {@code output}. */
    void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token) throws IOException;
}
