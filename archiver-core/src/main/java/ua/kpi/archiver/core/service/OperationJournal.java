package ua.kpi.archiver.core.service;

import ua.kpi.archiver.core.model.OperationLog;
import ua.kpi.archiver.core.model.OperationStatus;
import ua.kpi.archiver.core.model.OperationType;
import ua.kpi.archiver.core.repository.OperationLogRepository;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.concurrent.CancellationException;
import java.util.function.Function;

/**
 * Журнал операцій (ФВ-11): кожна операція фасаду пишеться як «виконується», а після завершення —
 * з результатом, часом і зрозумілим описом помилки.
 */
public class OperationJournal {

    @FunctionalInterface
    interface Operation<T> {
        T run() throws IOException;
    }

    private final OperationLogRepository repository;

    OperationJournal(OperationLogRepository repository) {
        this.repository = repository;
    }

    /**
     * Виконує операцію з записом у журнал.
     *
     * @param archiveId  архів, до якого належить операція, або {@code null}
     * @param details    опис успішного результату; отримує результат операції
     * @param resultArchiveId архів результату (наприклад, щойно створений), якщо до операції його не було
     */
    <T> T run(OperationType type, Long archiveId, Operation<T> operation,
              Function<T, String> details, Function<T, Long> resultArchiveId) throws IOException {
        OperationLog log = repository.save(new OperationLog(null, archiveId, type, LocalDateTime.now(), null,
                OperationStatus.IN_PROGRESS, null));
        try {
            T result = operation.run();
            Long id = archiveId != null ? archiveId : resultArchiveId.apply(result);
            repository.save(new OperationLog(log.id(), id, type, log.startedAt(), LocalDateTime.now(),
                    OperationStatus.SUCCESS, details.apply(result)));
            return result;
        } catch (CancellationException e) {
            finish(log, OperationStatus.CANCELLED, "Скасовано користувачем");
            throw e;
        } catch (IOException | RuntimeException e) {
            finish(log, OperationStatus.FAILED, describe(e));
            throw e;
        }
    }

    <T> T run(OperationType type, Long archiveId, Operation<T> operation, Function<T, String> details)
            throws IOException {
        return run(type, archiveId, operation, details, r -> null);
    }

    private void finish(OperationLog log, OperationStatus status, String details) {
        repository.save(new OperationLog(log.id(), log.archiveId(), log.type(), log.startedAt(), LocalDateTime.now(),
                status, details));
    }

    /** Повідомлення про помилку зрозумілою мовою для журналу й UI. */
    public static String describe(Throwable e) {
        String message = e.getMessage();
        return switch (e) {
            case java.nio.file.NoSuchFileException n -> "Файл не знайдено: " + message;
            case java.nio.file.AccessDeniedException a -> "Немає доступу до файлу: " + message;
            case java.nio.file.FileAlreadyExistsException f -> "Файл уже існує: " + message;
            default -> message != null ? message : e.getClass().getSimpleName();
        };
    }
}
