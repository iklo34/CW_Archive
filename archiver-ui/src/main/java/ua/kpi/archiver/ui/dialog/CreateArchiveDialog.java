package ua.kpi.archiver.ui.dialog;

import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.format.FormatCapabilities;
import ua.kpi.archiver.core.model.ArchiveFormat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Діалог створення архіву (ФВ-01): джерела, файл архіву, формат, рівень стиснення й коментар. */
public final class CreateArchiveDialog extends Dialog<CreateArchiveDialog.Request> {

    /** Що саме створити. */
    public record Request(Path target, ArchiveFormat format, List<Path> sources, CreateOptions options) {
    }

    private final ListView<Path> sources = new ListView<>();
    private final TextField target = new TextField();
    private final ComboBox<ArchiveFormat> format = new ComboBox<>();
    private final Slider level = new Slider(0, 9, CreateOptions.DEFAULT_LEVEL);
    private final TextArea comment = new TextArea();

    /**
     * @param capabilities можливості форматів; у списку лише ті, що вміють створювати архіви
     * @param folder       папка для нового архіву за замовчуванням
     */
    public CreateArchiveDialog(Window owner, Map<ArchiveFormat, FormatCapabilities> capabilities,
                               List<Path> initialSources, Path folder, int defaultLevel) {
        ButtonType ok = DialogSupport.setUp(this, owner, "Створення архіву",
                "Виберіть файли й папки та параметри нового архіву", "Створити");

        sources.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        sources.setPrefHeight(160);
        sources.setPlaceholder(new Label("Додайте файли або папки, чи перетягніть їх сюди"));
        sources.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Path path, boolean empty) {
                super.updateItem(path, empty);
                setText(empty || path == null ? null : (Files.isDirectory(path) ? "📁 " : "") + path);
            }
        });
        sources.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.DELETE) {
                sources.getItems().removeAll(List.copyOf(sources.getSelectionModel().getSelectedItems()));
            }
        });
        sources.setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) {
                e.acceptTransferModes(javafx.scene.input.TransferMode.COPY);
            }
            e.consume();
        });
        sources.setOnDragDropped(e -> {
            boolean ok2 = e.getDragboard().hasFiles();
            if (ok2) {
                addSources(e.getDragboard().getFiles().stream().map(File::toPath).toList());
            }
            e.setDropCompleted(ok2);
            e.consume();
        });

        Button addFiles = new Button("Файли…");
        addFiles.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Файли для архіву");
            List<File> files = chooser.showOpenMultipleDialog(getDialogPane().getScene().getWindow());
            if (files != null) {
                addSources(files.stream().map(File::toPath).toList());
            }
        });
        Button addFolder = new Button("Папку…");
        addFolder.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Папка для архіву");
            File dir = chooser.showDialog(getDialogPane().getScene().getWindow());
            if (dir != null) {
                addSources(List.of(dir.toPath()));
            }
        });
        Button remove = new Button("Прибрати");
        remove.disableProperty().bind(Bindings.isEmpty(sources.getSelectionModel().getSelectedItems()));
        remove.setOnAction(e ->
                sources.getItems().removeAll(List.copyOf(sources.getSelectionModel().getSelectedItems())));
        VBox sourceButtons = new VBox(6, addFiles, addFolder, remove);
        sourceButtons.getChildren().forEach(b -> ((Button) b).setMaxWidth(Double.MAX_VALUE));

        List<ArchiveFormat> creatable = new ArrayList<>();
        for (ArchiveFormat f : ArchiveFormat.values()) {
            FormatCapabilities c = capabilities.get(f);
            if (c != null && c.create()) {
                creatable.add(f);
            }
        }
        format.setItems(FXCollections.observableList(creatable));
        format.setCellFactory(view -> formatCell());
        format.setButtonCell(formatCell());
        format.setMaxWidth(Double.MAX_VALUE);
        if (!creatable.isEmpty()) {
            format.getSelectionModel().selectFirst();
        }
        format.valueProperty().addListener((obs, old, value) -> {
            changeExtension(old, value);
            FormatCapabilities c = value == null ? null : capabilities.get(value);
            comment.setDisable(c == null || !c.editComment());
        });
        comment.setDisable(format.getValue() == null || !capabilities.get(format.getValue()).editComment());

        Button browse = new Button("Огляд…");
        browse.setOnAction(e -> chooseTarget());
        HBox targetRow = new HBox(6, target, browse);
        HBox.setHgrow(target, Priority.ALWAYS);

        level.setValue(defaultLevel);
        level.setMajorTickUnit(1);
        level.setMinorTickCount(0);
        level.setSnapToTicks(true);
        level.setShowTickMarks(true);
        level.setShowTickLabels(true);
        Label levelHint = new Label();
        levelHint.textProperty().bind(Bindings.createStringBinding(() -> levelName((int) level.getValue()),
                level.valueProperty()));

        comment.setPrefRowCount(3);
        comment.setPromptText("Необов'язковий коментар до архіву");

        GridPane grid = DialogSupport.grid();
        HBox sourceRow = new HBox(6, sources, sourceButtons);
        HBox.setHgrow(sources, Priority.ALWAYS);
        grid.addRow(0, DialogSupport.label("Що архівувати:"), sourceRow);
        grid.addRow(1, DialogSupport.label("Формат:"), format);
        grid.addRow(2, DialogSupport.label("Файл архіву:"), targetRow);
        grid.addRow(3, DialogSupport.label("Рівень стиснення:"), new VBox(2, level, levelHint));
        grid.addRow(4, DialogSupport.label("Коментар:"), comment);
        getDialogPane().setContent(grid);
        getDialogPane().setPrefWidth(640);

        addSources(initialSources);
        if (target.getText().isEmpty() && folder != null && format.getValue() != null) {
            target.setText(folder.resolve("Архів" + format.getValue().defaultExtension()).toString());
        }

        getDialogPane().lookupButton(ok).disableProperty().bind(Bindings.createBooleanBinding(
                () -> sources.getItems().isEmpty() || DialogSupport.path(target) == null || format.getValue() == null,
                sources.getItems(), target.textProperty(), format.valueProperty()));

        setResultConverter(button -> button == ok
                ? new Request(DialogSupport.path(target), format.getValue(), List.copyOf(sources.getItems()),
                new CreateOptions((int) level.getValue(), comment.isDisabled() ? null : blankToNull(comment.getText())))
                : null);
    }

    public Optional<Request> ask() {
        return showAndWait();
    }

    private void addSources(List<Path> paths) {
        for (Path path : paths) {
            Path normalized = path.toAbsolutePath().normalize();
            if (!sources.getItems().contains(normalized)) {
                sources.getItems().add(normalized);
            }
        }
        // Перше джерело підказує ім'я архіву, поки користувач не задав власне.
        if (target.getText().isBlank() && !sources.getItems().isEmpty() && format.getValue() != null) {
            Path first = sources.getItems().getFirst();
            Path dir = first.getParent() == null ? first : first.getParent();
            String base = sources.getItems().size() == 1 ? stripExtension(first.getFileName()) : dir.getFileName() == null ? "Архів" : dir.getFileName().toString();
            target.setText(dir.resolve(base + format.getValue().defaultExtension()).toString());
        }
    }

    private void chooseTarget() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Зберегти архів як");
        ArchiveFormat f = format.getValue();
        if (f != null) {
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(f.displayName(),
                    f.extensions().stream().map(ext -> "*" + ext).toList()));
        }
        Path current = DialogSupport.path(target);
        if (current != null) {
            if (current.getParent() != null && Files.isDirectory(current.getParent())) {
                chooser.setInitialDirectory(current.getParent().toFile());
            }
            chooser.setInitialFileName(current.getFileName().toString());
        }
        File file = chooser.showSaveDialog(getDialogPane().getScene().getWindow());
        if (file != null) {
            Path chosen = file.toPath();
            if (f != null && ArchiveFormat.fromFileName(chosen.getFileName().toString()).filter(f::equals).isEmpty()) {
                chosen = chosen.resolveSibling(chosen.getFileName() + f.defaultExtension());
            }
            target.setText(chosen.toString());
        }
    }

    /** Замінює розширення в імені файлу архіву при зміні формату. */
    private void changeExtension(ArchiveFormat old, ArchiveFormat value) {
        Path current = DialogSupport.path(target);
        if (current == null || value == null) {
            return;
        }
        String name = current.getFileName().toString();
        if (old != null) {
            for (String ext : old.extensions()) {
                if (name.toLowerCase().endsWith(ext)) {
                    name = name.substring(0, name.length() - ext.length());
                    break;
                }
            }
        }
        target.setText(current.resolveSibling(name + value.defaultExtension()).toString());
    }

    private static String stripExtension(Path fileName) {
        String name = fileName.toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static ListCell<ArchiveFormat> formatCell() {
        return new ListCell<>() {
            @Override
            protected void updateItem(ArchiveFormat value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty || value == null ? null : value.displayName() + " (" + value.defaultExtension() + ")");
            }
        };
    }

    private static String levelName(int level) {
        return switch (level) {
            case 0 -> "0 — без стиснення";
            case 1, 2, 3 -> level + " — швидко";
            case 4, 5, 6 -> level + " — звичайно";
            default -> level + " — максимально";
        };
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }
}
