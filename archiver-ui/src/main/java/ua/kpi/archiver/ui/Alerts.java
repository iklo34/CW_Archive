package ua.kpi.archiver.ui;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.stage.Window;
import ua.kpi.archiver.core.service.OperationJournal;

/** Стандартні повідомлення користувачу українською мовою. */
public final class Alerts {

    private Alerts() {
    }

    public static void error(Window owner, String header, Throwable error) {
        show(owner, Alert.AlertType.ERROR, "Помилка", header, OperationJournal.describe(error));
    }

    public static void error(Window owner, String header, String message) {
        show(owner, Alert.AlertType.ERROR, "Помилка", header, message);
    }

    public static void info(Window owner, String header, String message) {
        show(owner, Alert.AlertType.INFORMATION, "Інформація", header, message);
    }

    public static void warning(Window owner, String header, String message) {
        show(owner, Alert.AlertType.WARNING, "Увага", header, message);
    }

    /** @return {@code true}, якщо користувач натиснув «Так» */
    public static boolean confirm(Window owner, String header, String message) {
        ButtonType yes = new ButtonType("Так", ButtonType.YES.getButtonData());
        ButtonType no = new ButtonType("Ні", ButtonType.NO.getButtonData());
        Alert alert = create(owner, Alert.AlertType.CONFIRMATION, "Підтвердження", header, message);
        alert.getButtonTypes().setAll(yes, no);
        return alert.showAndWait().filter(yes::equals).isPresent();
    }

    private static void show(Window owner, Alert.AlertType type, String title, String header, String message) {
        create(owner, type, title, header, message).showAndWait();
    }

    private static Alert create(Window owner, Alert.AlertType type, String title, String header, String message) {
        Alert alert = new Alert(type, message, ButtonType.OK);
        alert.getButtonTypes().setAll(new ButtonType("OK", ButtonType.OK.getButtonData()));
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setResizable(true);
        if (owner != null && owner.getScene() != null) {
            alert.getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        return alert;
    }
}
