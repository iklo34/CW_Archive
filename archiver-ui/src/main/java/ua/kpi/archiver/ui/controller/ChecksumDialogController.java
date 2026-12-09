package ua.kpi.archiver.ui.controller;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.stage.Window;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;
import ua.kpi.archiver.core.service.OperationJournal;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ChecksumAlgorithm;
import ua.kpi.archiver.core.model.ChecksumRecord;
import ua.kpi.archiver.ui.DialogSupport;
import ua.kpi.archiver.ui.Views;

/**
 * Діалог контрольної суми архіву (ФВ-07): алгоритм, необов'язковий еталон, а після обчислення —
 * значення з кнопкою копіювання та результат порівняння.
 */
public final class ChecksumDialogController extends Dialog<Void> {

    /** Запускає обчислення у фоні й повертає результат або помилку в потоці JavaFX. */
    @FunctionalInterface
    public interface Calculator {
        void compute(ChecksumAlgorithm algorithm, String expected);
    }

    private final Button calculateButton;

    @FXML private ComboBox<ChecksumAlgorithm> algorithm;
    @FXML private TextField expected;
    @FXML private TextField value;
    @FXML private Button copyButton;
    @FXML private Label result;
    @FXML private TextArea manifest;

    public ChecksumDialogController(Window owner, Archive archive, ArchiveManagerFacade facade, Calculator calculator) {
        ButtonType ok = DialogSupport.setUp(this, owner, "Контрольна сума",
                "Контрольна сума файлу " + archive.getName(), "Обчислити");
        Parent content = Views.load("checksum.fxml", this);
        getDialogPane().setContent(content);
        manifest.setText(facade.entryChecksumManifest(archive));
        calculateButton = (Button) getDialogPane().lookupButton(ok);
        ((Button) getDialogPane().lookupButton(DialogSupport.CANCEL)).setText("Закрити");
        // Діалог лишається відкритим і показує результат.
        calculateButton.addEventFilter(ActionEvent.ACTION, e -> {
            e.consume();
            calculateButton.setDisable(true);
            value.clear();
            show("Обчислення…", null);
            String reference = expected.getText().isBlank() ? null : expected.getText().strip();
            calculator.compute(algorithm.getValue(), reference);
        });
    }

    @FXML
    private void initialize() {
        algorithm.getItems().setAll(ChecksumAlgorithm.values());
        algorithm.setCellFactory(view -> algorithmCell());
        algorithm.setButtonCell(algorithmCell());
        algorithm.setValue(ChecksumAlgorithm.SHA256);
        copyButton.disableProperty().bind(value.textProperty().isEmpty());
    }

    void showResult(ChecksumRecord record) {
        calculateButton.setDisable(false);
        value.setText(record.value());
        if (record.valid() == null) {
            show("", null);
        } else {
            show(record.valid() ? "Збігається з еталоном" : "Не збігається з еталоном",
                    record.valid() ? "result-ok" : "result-bad");
        }
    }

    void showError(Throwable error) {
        calculateButton.setDisable(false);
        show(OperationJournal.describe(error), "result-bad");
    }

    private void show(String text, String style) {
        result.setText(text);
        result.getStyleClass().removeAll("result-ok", "result-bad");
        if (style != null) {
            result.getStyleClass().add(style);
        }
    }

    @FXML
    private void onCopy() {
        ClipboardContent content = new ClipboardContent();
        content.putString(value.getText());
        Clipboard.getSystemClipboard().setContent(content);
    }

    private static ListCell<ChecksumAlgorithm> algorithmCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(ChecksumAlgorithm item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : item.displayName());
            }
        };
    }
}
