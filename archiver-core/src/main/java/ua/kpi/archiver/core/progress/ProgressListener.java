package ua.kpi.archiver.core.progress;

/** Отримує сповіщення про хід тривалої операції. */
@FunctionalInterface
public interface ProgressListener {

    /** Слухач, що ігнорує сповіщення. */
    ProgressListener NONE = (done, total) -> { };

    /**
     * @param done  оброблено байтів
     * @param total загальний обсяг у байтах або {@code -1}, якщо він невідомий
     */
    void onProgress(long done, long total);
}
