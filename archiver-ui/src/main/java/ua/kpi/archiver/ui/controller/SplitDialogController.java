package ua.kpi.archiver.ui.controller;

import javafx.beans.binding.Bindings;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.ui.DialogSupport;
import ua.kpi.archiver.ui.Formats;
import ua.kpi.archiver.ui.PartSize;
import ua.kpi.archiver.ui.Views;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

/** Діалог розбиття архіву на частини заданого розміру (ФВ-09). */
public final class SplitDialogController extends Dialog<SplitDialogController.Request> {

    /** Розмір частини в байтах і папка для частин. */
    public record Request(long partSize, Path destination) {
    }

    private final Archive archive;

    @FXML private ComboBox<String> partSize;
    @FXML private TextField destination;
    @FXML private Label hint;

    public SplitDialogController(Window owner, Archive archive) {
        this.archive = archive;
        ButtonType ok = DialogSupport.setUp(this, owner, "Розбиття на частини",
                "Розбити " + archive.getName() + " (" + Formats.size(archive.getSize()) + ")", "Розбити");
        Parent content = Views.load("split.fxml", this);
        getDialogPane().setContent(content);
        getDialogPane().lookupButton(ok).disableProperty().bind(Bindings.createBooleanBinding(
                () -> problem() != null || DialogSupport.path(destination) == null,
                partSize.getEditor().textProperty(), destination.textProperty()));
        setResultConverter(button -> button == ok ? new Request(bytes(), DialogSupport.path(destination)) : null);
    }

    /** Окрема папка поруч з архівом: останній том ZIP має те саме ім'я, що й архів. */
    static Path partsFolder(Path archive) {
        return archive.toAbsolutePath().resolveSibling(archive.getFileName() + " - частини");
    }

    @FXML
    private void initialize() {
        partSize.getItems().setAll(PartSize.PRESETS);
        partSize.setValue(PartSize.PRESETS.getFirst());
        destination.setText(partsFolder(archive.getPath()).toString());
        hint.textProperty().bind(Bindings.createStringBinding(this::describe, partSize.getEditor().textProperty()));
    }

    @FXML
    private void onBrowse() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Папка для частин");
        Path now = DialogSupport.path(destination);
        if (now != null && Files.isDirectory(now)) {
            chooser.setInitialDirectory(now.toFile());
        }
        File dir = chooser.showDialog(getDialogPane().getScene().getWindow());
        if (dir != null) {
            destination.setText(dir.getPath());
        }
    }

    private long bytes() {
        return PartSize.parse(partSize.getEditor().getText(), archive.getFormat());
    }

    private String problem() {
        String problem = PartSize.problem(bytes(), archive.getFormat());
        return problem == null && bytes() >= archive.getSize()
                ? "Архів не більший за одну частину — розбивати нічого" : problem;
    }

    private String describe() {
        String problem = problem();
        if (problem != null) {
            return problem;
        }
        long parts = (archive.getSize() + bytes() - 1) / bytes();
        String naming = switch (archive.getFormat()) {
            case ZIP -> "томи .z01, .z02, … і останній .zip";
            case RAR -> "томи .part1.rar, .part2.rar, …";
            default -> "частини .001, .002, …";
        };
        return "Приблизно частин: " + parts + " (" + naming + ")";
    }
}
