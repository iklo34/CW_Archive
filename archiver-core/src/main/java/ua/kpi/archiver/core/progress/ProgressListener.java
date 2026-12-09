package ua.kpi.archiver.core.progress;

@FunctionalInterface
public interface ProgressListener {

    ProgressListener NONE = (done, total) -> { };

    void onProgress(long done, long total);
}
