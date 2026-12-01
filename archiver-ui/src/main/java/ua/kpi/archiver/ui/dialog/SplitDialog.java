package ua.kpi.archiver.ui.dialog;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.split.VolumeSplitter;
import ua.kpi.archiver.ui.Formats;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Діалог розбиття архіву на частини заданого розміру (ФВ-09). */
public final class SplitDialog extends Dialog<SplitDialog.Request> {

    /** Розмір частини в байтах і папка для частин. */
    public record Request(long partSize, Path destination) {
    }

    private enum Unit {
        KB("КБ", 1024L), MB("МБ", 1024L * 1024), GB("ГБ", 1024L * 1024 * 1024);

        final String title;
        final long bytes;

        Unit(String title, long bytes) {
            this.title = title;
            this.bytes = bytes;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public SplitDialog(Window owner, Archive archive) {
        ButtonType ok = DialogSupport.setUp(this, owner, "Розбиття на частини",
                "Розбити " + archive.getName() + " (" + Formats.size(archive.getSize()) + ")", "Розбити");

        Spinner<Integer> amount = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 1_000_000, 100));
        amount.setEditable(true);
        ComboBox<Unit> unit = new ComboBox<>(FXCollections.observableArrayList(Unit.values()));
        unit.setValue(Unit.MB);
        HBox sizeRow = new HBox(6, amount, unit);

        TextField destination = new TextField(archive.getPath().toAbsolutePath().getParent().toString());
        Button browse = new Button("Огляд…");
        browse.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Папка для частин");
            Path current = DialogSupport.path(destination);
            if (current != null && Files.isDirectory(current)) {
                chooser.setInitialDirectory(current.toFile());
            }
            File dir = chooser.showDialog(getDialogPane().getScene().getWindow());
            if (dir != null) {
                destination.setText(dir.getPath());
            }
        });
        HBox destinationRow = new HBox(6, destination, browse);
        HBox.setHgrow(destination, Priority.ALWAYS);

        Label hint = new Label();
        hint.setWrapText(true);
        hint.textProperty().bind(Bindings.createStringBinding(() -> describe(archive, bytes(amount, unit)),
                amount.valueProperty(), unit.valueProperty()));

        GridPane grid = DialogSupport.grid();
        grid.addRow(0, DialogSupport.label("Розмір частини:"), sizeRow);
        grid.addRow(1, DialogSupport.label("Зберегти в:"), destinationRow);
        grid.add(hint, 0, 2, 2, 1);
        getDialogPane().setContent(grid);
        getDialogPane().setPrefWidth(520);

        getDialogPane().lookupButton(ok).disableProperty().bind(Bindings.createBooleanBinding(
                () -> !isValid(archive, bytes(amount, unit)) || DialogSupport.path(destination) == null,
                amount.valueProperty(), unit.valueProperty(), destination.textProperty()));

        setResultConverter(button -> button == ok
                ? new Request(bytes(amount, unit), DialogSupport.path(destination)) : null);
    }

    public Optional<Request> ask() {
        return showAndWait();
    }

    private static long bytes(Spinner<Integer> amount, ComboBox<Unit> unit) {
        Integer value = amount.getValue();
        return value == null || unit.getValue() == null ? 0 : value * unit.getValue().bytes;
    }

    private static boolean isValid(Archive archive, long partSize) {
        return partSize >= VolumeSplitter.MIN_PART_SIZE
                && partSize < archive.getSize()
                && (archive.getFormat() != ArchiveFormat.ZIP || partSize <= VolumeSplitter.MAX_ZIP_PART_SIZE);
    }

    private static String describe(Archive archive, long partSize) {
        if (partSize < VolumeSplitter.MIN_PART_SIZE) {
            return "Мінімальний розмір частини — " + Formats.size(VolumeSplitter.MIN_PART_SIZE) + ".";
        }
        if (partSize >= archive.getSize()) {
            return "Частина не менша за весь архів — розбивати нічого.";
        }
        if (archive.getFormat() == ArchiveFormat.ZIP && partSize > VolumeSplitter.MAX_ZIP_PART_SIZE) {
            return "Частина ZIP не може перевищувати 4 ГБ.";
        }
        long parts = (archive.getSize() + partSize - 1) / partSize;
        String naming = switch (archive.getFormat()) {
            case ZIP -> "томи .z01, .z02, … і останній .zip";
            case RAR -> "томи .part1.rar, .part2.rar, …";
            default -> "частини .001, .002, …";
        };
        return "Приблизно частин: " + parts + " (" + naming + ").";
    }
}
