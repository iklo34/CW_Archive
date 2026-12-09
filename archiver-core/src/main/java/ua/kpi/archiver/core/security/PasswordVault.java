package ua.kpi.archiver.core.security;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Паролі архівів. Зберігаються лише в пам'яті до закриття програми. */
public final class PasswordVault {

    private final Map<Path, String> passwords = new ConcurrentHashMap<>();

    public void put(Path archive, String password) {
        passwords.put(key(archive), password);
    }

    public String get(Path archive) {
        return passwords.get(key(archive));
    }

    public void forget(Path archive) {
        passwords.remove(key(archive));
    }

    private static Path key(Path archive) {
        return archive.toAbsolutePath().normalize();
    }
}
