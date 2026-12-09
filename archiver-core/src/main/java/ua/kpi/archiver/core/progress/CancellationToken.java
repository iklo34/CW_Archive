package ua.kpi.archiver.core.progress;

import java.util.concurrent.CancellationException;

public final class CancellationToken {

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

    public void throwIfCancelled() {
        if (cancelled) {
            throw new CancellationException("Операцію скасовано користувачем");
        }
    }
}
