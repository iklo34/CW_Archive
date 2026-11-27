package ua.kpi.archiver.core.progress;

import java.util.concurrent.CancellationException;

/** Прапорець скасування тривалої операції; безпечний для використання з кількох потоків. */
public final class CancellationToken {

    /** Токен, який ніколи не скасовується. */
    public static final CancellationToken NONE = new CancellationToken();

    private volatile boolean cancelled;

    public void cancel() {
        if (this != NONE) {
            cancelled = true;
        }
    }

    public boolean isCancelled() {
        return cancelled;
    }

    /** @throws CancellationException якщо операцію скасовано */
    public void throwIfCancelled() {
        if (cancelled) {
            throw new CancellationException("Операцію скасовано користувачем");
        }
    }
}
