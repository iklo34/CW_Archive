package ua.kpi.archiver.core.progress;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Копіює потоки з підрахунком загального прогресу операції та перевіркою скасування. */
public final class ProgressTracker {

    private static final int BUFFER_SIZE = 64 * 1024;

    private final long total;
    private final ProgressListener listener;
    private final CancellationToken token;
    private long done;

    public ProgressTracker(long total, ProgressListener listener, CancellationToken token) {
        this.total = total;
        this.listener = listener;
        this.token = token;
    }

    /** Копіює {@code in} у {@code out}; потоки не закриваються. */
    public void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = in.read(buffer)) != -1) {
            token.throwIfCancelled();
            out.write(buffer, 0, read);
            advance(read);
        }
    }

    public void advance(long bytes) {
        done += bytes;
        listener.onProgress(done, total);
    }

    public void checkCancelled() {
        token.throwIfCancelled();
    }
}
