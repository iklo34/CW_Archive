package ua.kpi.archiver.core.security;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Паролі архівів на час роботи програми. Зберігаються лише в пам'яті:
 * ні в базу даних, ні в журнал операцій не потрапляють.
 */
public final class PasswordVault {

    private final Map<Path, String> passwords = new ConcurrentHashMap<>();

    public void put(Path archive, String password) {
        passwords.put(key(archive), password);
    }

    /** @return пароль або {@code null}, якщо його не введено */
    public String get(Path archive) {
        return passwords.get(key(archive));
    }

    /** Забуває пароль, що не підійшов, щоб наступного разу його запитали знову. */
    public void forget(Path archive) {
        passwords.remove(key(archive));
    }

    private static Path key(Path archive) {
        return archive.toAbsolutePath().normalize();
    }
}
