package ua.kpi.archiver.core.repository;

import java.util.Map;
import java.util.Optional;

/** Налаштування програми у вигляді пар ключ — значення. */
public interface SettingsRepository {

    Optional<String> get(String key);

    /** Записує значення; {@code null} видаляє ключ. */
    void put(String key, String value);

    Map<String, String> getAll();
}
