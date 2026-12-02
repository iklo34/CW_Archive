package ua.kpi.archiver.ui.controller;

import javafx.application.Platform;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;
import ua.kpi.archiver.ui.DialogSupport;

import java.nio.file.Path;

/** Діалог запиту пароля до архіву; результат — введений пароль. */
public class PasswordDialogController extends Dialog<String> {

    public PasswordDialogController(Window owner, Path archive, boolean wrongPassword) {
        ButtonType ok = DialogSupport.setUp(this, owner, "Пароль",
                wrongPassword ? "Неправильний пароль. Спробуйте ще раз." : "Архів захищено паролем", "Продовжити");
        PasswordField password = new PasswordField();
        Label label = DialogSupport.label("Пароль:");
        label.setLabelFor(password);
        GridPane grid = DialogSupport.grid();
        grid.addRow(0, DialogSupport.label("Архів:"), new Label(archive.getFileName().toString()));
        grid.addRow(1, label, password);
        getDialogPane().setContent(grid);
        getDialogPane().setPrefWidth(420);
        getDialogPane().lookupButton(ok).disableProperty().bind(password.textProperty().isEmpty());
        setResultConverter(button -> button == ok ? password.getText() : null);
        setOnShown(e -> Platform.runLater(password::requestFocus));
    }
}
