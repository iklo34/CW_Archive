package ua.kpi.archiver.ui.controller;

import javafx.beans.binding.Bindings;
import javafx.beans.property.SimpleObjectProperty;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.format.FormatCapabilities;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.ui.DialogSupport;
import ua.kpi.archiver.ui.PartSize;
import ua.kpi.archiver.ui.Views;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

/** Діалог створення архіву (ФВ-01): джерела, файл, формат, рівень стиснення, розмір частини й коментар. */
public final class CreateArchiveDialogController extends Dialog<CreateArchiveDialogController.Request> {

    /** Що створити; {@code partSize == 0} — не розбивати. */
    public record Request(Path target, ArchiveFormat format, List<Path> sources, CreateOptions options, long partSize) {
    }

    private final Function<ArchiveFormat, FormatCapabilities> capabilities;
    private final Consumer<Window> openSettings;
    private final SimpleObjectProperty<FormatCapabilities> current =
            new SimpleObjectProperty<>(FormatCapabilities.unavailable());

    @FXML private ListView<Path> sources;
    @FXML private Button removeButton;
    @FXML private ComboBox<ArchiveFormat> format;
    @FXML private Label toolHint;
    @FXML private Button settingsButton;
    @FXML private TextField target;
    @FXML private Slider level;
    @FXML private Label levelHint;
    @FXML private CheckBox split;
    @FXML private ComboBox<String> partSize;
    @FXML private Label partHint;
    @FXML private TextArea comment;

    /**
     * @param folder       папка для нового архіву, якщо джерел ще немає
     * @param openSettings відкриває налаштування, щоб указати шлях до утиліти
     */
    public CreateArchiveDialogController(Window owner, Function<ArchiveFormat, FormatCapabilities> capabilities,
                                         Consumer<Window> openSettings, List<Path> initialSources,
                                         Path folder, int defaultLevel) {
        this.capabilities = capabilities;
        this.openSettings = openSettings;
        ButtonType ok = DialogSupport.setUp(this, owner, "Створення архіву",
                "Виберіть файли й папки та параметри нового архіву", "Створити");
        Parent content = Views.load("create-archive.fxml", this);
        getDialogPane().setContent(content);
        level.setValue(defaultLevel);
        addSources(initialSources);
        if (target.getText().isEmpty() && folder != null) {
            target.setText(folder.resolve("Архів" + format.getValue().defaultExtension()).toString());
        }
        getDialogPane().lookupButton(ok).disableProperty().bind(Bindings.createBooleanBinding(
                () -> sources.getItems().isEmpty() || DialogSupport.path(target) == null || !current.get().create()
                        || (split.isSelected() && partProblem() != null),
                sources.getItems(), target.textProperty(), current, format.valueProperty(),
                split.selectedProperty(), partSize.getEditor().textProperty()));
        setResultConverter(button -> button == ok ? request() : null);
    }

    @FXML
    private void initialize() {
        sources.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        sources.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Path path, boolean empty) {
                super.updateItem(path, empty);
                setText(empty || path == null ? null : path + (Files.isDirectory(path) ? File.separator : ""));
            }
        });
        removeButton.disableProperty().bind(Bindings.isEmpty(sources.getSelectionModel().getSelectedItems()));

        format.getItems().setAll(ArchiveFormat.values());
        format.setCellFactory(view -> formatCell());
        format.setButtonCell(formatCell());
        format.setValue(ArchiveFormat.ZIP);
        format.valueProperty().addListener((obs, old, value) -> {
            changeExtension(old, value);
            refreshCapabilities();
        });
        levelHint.textProperty().bind(Bindings.createStringBinding(
                () -> levelName((int) Math.round(level.getValue())), level.valueProperty()));

        partSize.getItems().setAll(PartSize.PRESETS);
        partSize.setValue(PartSize.PRESETS.getFirst());
        partSize.disableProperty().bind(split.selectedProperty().not());
        partHint.textProperty().bind(Bindings.createStringBinding(() -> {
            String problem = split.isSelected() ? partProblem() : null;
            return problem == null ? "" : problem;
        }, split.selectedProperty(), partSize.getEditor().textProperty(), format.valueProperty()));
        refreshCapabilities();
    }

    private void refreshCapabilities() {
        FormatCapabilities c = capabilities.apply(format.getValue());
        current.set(c);
        comment.setDisable(!c.editComment());
        split.setDisable(!c.split());
        if (!c.split()) {
            split.setSelected(false);
        }
        toolHint.setText(c.create() ? "" : "Для створення " + format.getValue().displayName()
                + " потрібна зовнішня утиліта. Вкажіть шлях до неї або оберіть інший формат.");
        for (var node : List.of(toolHint, settingsButton)) {
            node.setVisible(!c.create());
            node.setManaged(!c.create());
        }
    }

    private String partProblem() {
        ArchiveFormat f = format.getValue();
        return PartSize.problem(PartSize.parse(partSize.getEditor().getText(), f), f);
    }

    private Request request() {
        ArchiveFormat f = format.getValue();
        String text = comment.isDisabled() || comment.getText().isBlank() ? null : comment.getText();
        return new Request(DialogSupport.path(target), f, List.copyOf(sources.getItems()),
                new CreateOptions((int) Math.round(level.getValue()), text),
                split.isSelected() ? PartSize.parse(partSize.getEditor().getText(), f) : 0);
    }

    @FXML
    private void onSettings() {
        openSettings.accept(getDialogPane().getScene().getWindow());
        refreshCapabilities();
    }

    // ---- Джерела ----

    @FXML
    private void onAddFiles() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Файли для архіву");
        List<File> files = chooser.showOpenMultipleDialog(getDialogPane().getScene().getWindow());
        if (files != null) {
            addSources(files.stream().map(File::toPath).toList());
        }
    }

    @FXML
    private void onAddFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Папка для архіву");
        File dir = chooser.showDialog(getDialogPane().getScene().getWindow());
        if (dir != null) {
            addSources(List.of(dir.toPath()));
        }
    }

    @FXML
    private void onRemove() {
        sources.getItems().removeAll(List.copyOf(sources.getSelectionModel().getSelectedItems()));
    }

    @FXML
    private void onSourceKey(KeyEvent e) {
        if (e.getCode() == KeyCode.DELETE) {
            onRemove();
        }
    }

    @FXML
    private void onDragOver(DragEvent e) {
        if (e.getDragboard().hasFiles()) {
            e.acceptTransferModes(TransferMode.COPY);
        }
        e.consume();
    }

    @FXML
    private void onDragDropped(DragEvent e) {
        boolean files = e.getDragboard().hasFiles();
        if (files) {
            addSources(e.getDragboard().getFiles().stream().map(File::toPath).toList());
        }
        e.setDropCompleted(files);
        e.consume();
    }

    private void addSources(List<Path> paths) {
        for (Path path : paths) {
            Path normalized = path.toAbsolutePath().normalize();
            if (!sources.getItems().contains(normalized)) {
                sources.getItems().add(normalized);
            }
        }
        // Перше джерело підказує ім'я архіву, поки користувач не задав власне.
        if (target.getText().isBlank() && !sources.getItems().isEmpty()) {
            Path first = sources.getItems().getFirst();
            Path dir = first.getParent() == null ? first : first.getParent();
            Path named = sources.getItems().size() == 1 ? first.getFileName() : dir.getFileName();
            String base = named == null ? "Архів" : Files.isDirectory(first) || sources.getItems().size() > 1
                    ? named.toString() : stripExtension(named.toString());
            target.setText(dir.resolve(base + format.getValue().defaultExtension()).toString());
        }
    }

    // ---- Файл архіву ----

    @FXML
    private void onBrowse() {
        ArchiveFormat f = format.getValue();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Зберегти архів як");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(f.displayName(),
                f.extensions().stream().map(ext -> "*" + ext).toList()));
        Path now = DialogSupport.path(target);
        if (now != null && now.getFileName() != null) {
            if (Files.isDirectory(now.getParent())) {
                chooser.setInitialDirectory(now.getParent().toFile());
            }
            chooser.setInitialFileName(now.getFileName().toString());
        }
        File file = chooser.showSaveDialog(getDialogPane().getScene().getWindow());
        if (file != null) {
            Path chosen = file.toPath();
            if (ArchiveFormat.fromFileName(file.getName()).filter(f::equals).isEmpty()) {
                chosen = chosen.resolveSibling(file.getName() + f.defaultExtension());
            }
            target.setText(chosen.toString());
        }
    }

    /** Замінює розширення в імені файлу архіву при зміні формату. */
    private void changeExtension(ArchiveFormat old, ArchiveFormat value) {
        Path now = DialogSupport.path(target);
        if (now == null || now.getFileName() == null) {
            return;
        }
        String name = now.getFileName().toString();
        for (String ext : old.extensions()) {
            if (name.toLowerCase(Locale.ROOT).endsWith(ext)) {
                name = name.substring(0, name.length() - ext.length());
                break;
            }
        }
        target.setText(now.resolveSibling(name + value.defaultExtension()).toString());
    }

    private static String stripExtension(String name) {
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
        return level + (level == 0 ? " — без стиснення" : level <= 3 ? " — швидко"
                : level <= 6 ? " — звичайно" : " — максимально");
    }
}
