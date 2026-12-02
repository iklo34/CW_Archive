package ua.kpi.archiver.core.security;

import java.io.IOException;
import java.nio.file.Path;

/** Архів зашифровано, а пароль не задано або він неправильний. */
public class PasswordRequiredException extends IOException {

    private final transient Path archive;
    private final boolean wrongPassword;

    /** @param wrongPassword {@code true}, якщо пароль уже було введено, але він не підійшов */
    public PasswordRequiredException(Path archive, boolean wrongPassword) {
        super((wrongPassword ? "Неправильний пароль до архіву " : "Потрібен пароль до архіву ") + archive.getFileName());
        this.archive = archive;
        this.wrongPassword = wrongPassword;
    }

    public Path archive() {
        return archive;
    }

    public boolean isWrongPassword() {
        return wrongPassword;
    }
}
