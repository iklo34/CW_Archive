package ua.kpi.archiver.ui.dialog;

import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.stage.Window;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Objects;

/** Спільні заготовки для діалогів: кнопки українською, сітка «підпис — поле», розбір шляхів. */
final class DialogSupport {

    static final ButtonType CANCEL = new ButtonType("Скасувати", ButtonBar.ButtonData.CANCEL_CLOSE);

    private DialogSupport() {
    }

    /** Налаштовує заголовок, власника, стилі й кнопки; повертає кнопку підтвердження. */
    static ButtonType setUp(Dialog<?> dialog, Window owner, String title, String header, String okText) {
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        dialog.setResizable(true);
        ButtonType ok = new ButtonType(okText, ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(ok, CANCEL);
        if (owner != null && owner.getScene() != null) {
            dialog.getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }
        return ok;
    }

    /** Сітка з двох колонок: підписи й поля, друга колонка розтягується. */
    static GridPane grid() {
        GridPane grid = new GridPane();
        grid.getStyleClass().add("dialog-grid");
        ColumnConstraints labels = new ColumnConstraints();
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        fields.setFillWidth(true);
        grid.getColumnConstraints().setAll(labels, fields);
        return grid;
    }

    static Label label(String text) {
        Label label = new Label(text);
        label.setMinWidth(Label.USE_PREF_SIZE);
        return label;
    }

    /** Шлях із текстового поля або {@code null}, якщо поле порожнє чи шлях некоректний. */
    static Path path(TextField field) {
        String text = Objects.requireNonNullElse(field.getText(), "").strip();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Path.of(text).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            return null;
        }
    }
}
