package ua.kpi.archiver.ui.dialog;

import javafx.collections.FXCollections;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Window;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ChecksumAlgorithm;
import ua.kpi.archiver.core.model.ChecksumRecord;

import java.util.Optional;

/** Діалог обчислення контрольної суми файлу архіву (ФВ-07) з необов'язковим еталоном. */
public final class ChecksumDialog extends Dialog<ChecksumDialog.Request> {

    /** Алгоритм і еталонне значення ({@code null}, якщо порівнювати не треба). */
    public record Request(ChecksumAlgorithm algorithm, String expected) {
    }

    public ChecksumDialog(Window owner, Archive archive) {
        ButtonType ok = DialogSupport.setUp(this, owner, "Контрольна сума",
                "Контрольна сума файлу " + archive.getName(), "Обчислити");

        ComboBox<ChecksumAlgorithm> algorithm = new ComboBox<>(
                FXCollections.observableArrayList(ChecksumAlgorithm.values()));
        algorithm.setCellFactory(view -> algorithmCell());
        algorithm.setButtonCell(algorithmCell());
        algorithm.setValue(ChecksumAlgorithm.SHA256);
        algorithm.setMaxWidth(Double.MAX_VALUE);

        TextField expected = new TextField();
        expected.setPromptText("Вставте еталонне значення, щоб перевірити збіг (необов'язково)");
        expected.setPrefColumnCount(40);

        GridPane grid = DialogSupport.grid();
        grid.addRow(0, DialogSupport.label("Алгоритм:"), algorithm);
        grid.addRow(1, DialogSupport.label("Еталон:"), expected);
        getDialogPane().setContent(grid);

        setResultConverter(button -> button == ok
                ? new Request(algorithm.getValue(), expected.getText().isBlank() ? null : expected.getText().strip())
                : null);
    }

    public Optional<Request> ask() {
        return showAndWait();
    }

    /** Показує обчислене значення у полі, з якого його можна скопіювати. */
    public static void showResult(Window owner, Archive archive, ChecksumRecord record, String entryManifest) {
        Dialog<Void> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Контрольна сума");
        dialog.setHeaderText(record.algorithm().displayName() + " файлу " + archive.getName());
        dialog.setResizable(true);
        dialog.getDialogPane().getButtonTypes().setAll(new ButtonType("Закрити", ButtonBar.ButtonData.OK_DONE));
        if (owner != null && owner.getScene() != null) {
            dialog.getDialogPane().getStylesheets().addAll(owner.getScene().getStylesheets());
        }

        TextField value = new TextField(record.value());
        value.setEditable(false);
        value.setPrefColumnCount(48);

        GridPane grid = DialogSupport.grid();
        grid.addRow(0, DialogSupport.label("Значення:"), value);
        if (record.valid() != null) {
            Label match = new Label(record.valid() ? "✔ Збігається з еталоном" : "✖ Не збігається з еталоном");
            match.getStyleClass().add(record.valid() ? "result-ok" : "result-bad");
            grid.addRow(1, DialogSupport.label("Перевірка:"), match);
        }
        if (entryManifest != null && !entryManifest.isBlank()) {
            TextArea manifest = new TextArea(entryManifest);
            manifest.setEditable(false);
            manifest.setPrefRowCount(8);
            manifest.setStyle("-fx-font-family: monospace;");
            grid.addRow(2, DialogSupport.label("CRC-32 записів (SFV):"), manifest);
        }
        dialog.getDialogPane().setContent(grid);
        dialog.showAndWait();
    }

    private static ListCell<ChecksumAlgorithm> algorithmCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(ChecksumAlgorithm value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty || value == null ? null : value.displayName());
            }
        };
    }
}
