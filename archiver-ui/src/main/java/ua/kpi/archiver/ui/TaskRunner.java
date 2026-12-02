package ua.kpi.archiver.ui;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.concurrent.Task;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.stage.Window;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.security.PasswordRequiredException;

import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Виконує операції фасаду у фоновому потоці, щоб інтерфейс не зависав: показує прогрес
 * у рядку стану, дозволяє скасувати операцію й повідомляє про помилки.
 * Одночасно виконується не більше однієї операції.
 */
public final class TaskRunner {

    /** Робота, що отримує слухача прогресу й токен скасування. */
    @FunctionalInterface
    public interface Work<T> {
        T run(ProgressListener listener, CancellationToken token) throws Exception;
    }

    private final Label statusLabel;
    private final ProgressBar progressBar;
    private final Button cancelButton;
    private final Supplier<Window> owner;
    private final Predicate<PasswordRequiredException> passwordPrompt;
    private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper(false);

    /** @param passwordPrompt запитує пароль до архіву; {@code false} — користувач відмовився */
    public TaskRunner(Label statusLabel, ProgressBar progressBar, Button cancelButton, Supplier<Window> owner,
                      Predicate<PasswordRequiredException> passwordPrompt) {
        this.passwordPrompt = passwordPrompt;
        this.statusLabel = statusLabel;
        this.progressBar = progressBar;
        this.cancelButton = cancelButton;
        this.owner = owner;
    }

    public ReadOnlyBooleanProperty busyProperty() {
        return busy.getReadOnlyProperty();
    }

    public boolean isBusy() {
        return busy.get();
    }

    /**
     * Запускає операцію. Якщо архів запаролено, запитує пароль і повторює її.
     *
     * @param title     опис для рядка стану, наприклад «Тестування архіву»
     * @param work      робота у фоновому потоці
     * @param onSuccess дія в потоці JavaFX після успішного завершення
     */
    public <T> void run(String title, Work<T> work, Consumer<T> onSuccess) {
        run(title, work, onSuccess, error -> {
            if (error instanceof PasswordRequiredException required) {
                if (passwordPrompt.test(required)) {
                    run(title, work, onSuccess);
                }
            } else if (!(error instanceof CancellationException)) {
                Alerts.error(owner.get(), title + ": не вдалося виконати", error);
            }
        });
    }

    /** Варіант із власною обробкою помилки; скасування теж передається як {@link CancellationException}. */
    public <T> void run(String title, Work<T> work, Consumer<T> onSuccess, Consumer<Throwable> onFailure) {
        if (busy.get()) {
            return;
        }
        CancellationToken token = new CancellationToken();
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.run((done, total) -> {
                    if (total > 0) {
                        updateProgress(Math.min(done, total), total);
                    } else {
                        updateProgress(-1, 1);
                    }
                }, token);
            }
        };

        busy.set(true);
        statusLabel.setText(title + "…");
        progressBar.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        progressBar.progressProperty().bind(task.progressProperty());
        progressBar.setVisible(true);
        cancelButton.setVisible(true);
        cancelButton.setDisable(false);
        cancelButton.setOnAction(e -> {
            token.cancel();
            cancelButton.setDisable(true);
            statusLabel.setText(title + ": скасування…");
        });

        task.setOnSucceeded(e -> {
            finish(title + ": готово");
            onSuccess.accept(task.getValue());
        });
        task.setOnFailed(e -> {
            Throwable error = task.getException();
            finish(title + (error instanceof CancellationException ? ": скасовано"
                    : error instanceof PasswordRequiredException ? ": потрібен пароль" : ": помилка"));
            onFailure.accept(error);
        });

        Thread.ofVirtual().name("archiver-task").start(task);
    }

    /** Показує повідомлення в рядку стану, якщо зараз не виконується операція. */
    public void status(String message) {
        if (Platform.isFxApplicationThread() && !busy.get()) {
            statusLabel.setText(message);
        }
    }

    private void finish(String message) {
        progressBar.progressProperty().unbind();
        progressBar.setVisible(false);
        cancelButton.setVisible(false);
        cancelButton.setOnAction(null);
        statusLabel.setText(message);
        busy.set(false);
    }
}
