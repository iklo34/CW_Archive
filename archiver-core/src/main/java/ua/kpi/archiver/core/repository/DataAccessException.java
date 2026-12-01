package ua.kpi.archiver.core.repository;

/** Помилка доступу до бази даних (обгортка над {@link java.sql.SQLException}). */
public class DataAccessException extends RuntimeException {

    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
