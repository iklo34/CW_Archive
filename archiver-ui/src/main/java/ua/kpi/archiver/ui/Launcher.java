package ua.kpi.archiver.ui;

/**
 * Точка входу для запуску з class path (jar, jpackage): JavaFX вимагає, щоб головний клас
 * не був нащадком {@link javafx.application.Application}, якщо JavaFX не на module path.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        ArchiverApp.main(args);
    }
}
