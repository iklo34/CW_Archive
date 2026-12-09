package ua.kpi.archiver.ui.controller;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.geometry.Side;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;
import ua.kpi.archiver.core.format.FormatCapabilities;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.security.PasswordRequiredException;
import ua.kpi.archiver.core.split.VolumeSplitter;
import ua.kpi.archiver.core.content.SizeStatisticsVisitor;
import ua.kpi.archiver.ui.Alerts;
import ua.kpi.archiver.ui.ArchiverApp;
import ua.kpi.archiver.ui.Formats;
import ua.kpi.archiver.ui.TaskRunner;
import ua.kpi.archiver.ui.Views;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Контролер головного вікна: панель інструментів, дерево папок архіву, таблиця записів і команди. */
public class MainController {

    /** Папки вгорі, далі за ім'ям без урахування регістру. */
    private static final Comparator<ArchiveEntry> ENTRY_ORDER = Comparator
            .comparing((ArchiveEntry e) -> !e.isDirectory())
            .thenComparing(ArchiveEntry::getName, String.CASE_INSENSITIVE_ORDER);

    private final ArchiveManagerFacade facade;
    private Stage stage;
    private TaskRunner tasks;
    private Archive archive;

    @FXML private Menu recentMenu;
    @FXML private MenuItem metadataMenuItem;
    @FXML private MenuItem mergeMenuItem;
    @FXML private MenuItem newMenuItem;
    @FXML private MenuItem openMenuItem;
    @FXML private MenuItem settingsMenuItem;
    @FXML private TabPane tabs;
    @FXML private Button createButton;
    @FXML private Button openButton;
    @FXML private Button addButton;
    @FXML private Button deleteButton;
    @FXML private Button extractButton;
    @FXML private Button testButton;
    @FXML private Button checksumButton;
    @FXML private Button splitButton;
    @FXML private Button shareButton;
    @FXML private TreeView<FolderEntry> folderTree;
    @FXML private TableView<ArchiveEntry> entryTable;
    @FXML private TableColumn<ArchiveEntry, String> nameColumn;
    @FXML private TableColumn<ArchiveEntry, Long> sizeColumn;
    @FXML private TableColumn<ArchiveEntry, Long> packedColumn;
    @FXML private TableColumn<ArchiveEntry, String> modifiedColumn;
    @FXML private TableColumn<ArchiveEntry, String> crcColumn;
    @FXML private Label statusLabel;
    @FXML private ProgressBar progressBar;
    @FXML private Button cancelButton;
    @FXML private NetworkController networkController;

    public MainController(ArchiveManagerFacade facade) {
        this.facade = facade;
    }

    @FXML
    private void initialize() {
        tasks = new TaskRunner(statusLabel, progressBar, cancelButton, this::window, this::askPassword);
        networkController.attach(tasks, this::window, this::showArchive, this::updateCommands);
        setUpTree();
        setUpTable();
        recentMenu.setOnShowing(e -> refreshRecentMenu());
        refreshRecentMenu();
        tasks.busyProperty().addListener((obs, old, busy) -> updateCommands());
        entryTable.getSelectionModel().getSelectedItems().addListener(
                (ListChangeListener<ArchiveEntry>) change -> updateCommands());
        updateCommands();
    }

    /** Прив'язує контролер до вікна після завантаження FXML: заголовок і перетягування файлів. */
    public void attach(Stage stage) {
        this.stage = stage;
        Scene scene = stage.getScene();
        scene.setOnDragOver(this::onDragOver);
        scene.setOnDragExited(e -> scene.getRoot().getStyleClass().remove("drop-target"));
        scene.setOnDragDropped(this::onDragDropped);
    }

    private Window window() {
        return stage;
    }

    // ---- Доступність команд ----

    /** Вмикає лише ті команди, які має сенс виконати: є архів, формат їх підтримує й немає іншої операції. */
    private void updateCommands() {
        boolean busy = tasks.isBusy();
        FormatCapabilities caps = archive == null ? FormatCapabilities.unavailable()
                : facade.capabilities(archive.getFormat());
        boolean exists = archive != null;
        boolean hasSelection = !entryTable.getSelectionModel().getSelectedItems().isEmpty();

        createButton.setDisable(busy);
        newMenuItem.setDisable(busy);
        openMenuItem.setDisable(busy);
        mergeMenuItem.setDisable(busy);
        recentMenu.setDisable(busy);
        openButton.setDisable(busy);
        addButton.setDisable(busy || !caps.modify());
        deleteButton.setDisable(busy || !caps.modify() || !hasSelection);
        extractButton.setDisable(busy || !caps.extract());
        testButton.setDisable(busy || !caps.test());
        checksumButton.setDisable(busy || !exists);
        splitButton.setDisable(busy || !caps.split());
        shareButton.setDisable(busy || !exists);
        shareButton.setText(exists && facade.isShared(archive) ? "Закрити доступ" : "Поділитися");
        settingsMenuItem.setDisable(busy);
        metadataMenuItem.setDisable(busy || !exists);
    }

    // ---- Дерево й таблиця ----

    private void setUpTree() {
        folderTree.setShowRoot(true);
        folderTree.setCellFactory(view -> new TreeCell<>() {
            @Override
            protected void updateItem(FolderEntry folder, boolean empty) {
                super.updateItem(folder, empty);
                if (empty || folder == null) {
                    setText(null);
                } else {
                    setText(folder.getRelativePath().isEmpty() ? archive.getName() : folder.getName());
                }
            }
        });
        folderTree.getSelectionModel().selectedItemProperty().addListener((obs, old, item) ->
                showFolder(item == null ? null : item.getValue()));
    }

    private void setUpTable() {
        entryTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        nameColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                (c.getValue().isDirectory() ? "📁 " : "") + c.getValue().getName()));
        sizeColumn.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(
                c.getValue().isDirectory() ? null : c.getValue().getSize()));
        packedColumn.setCellValueFactory(c -> new ReadOnlyObjectWrapper<>(
                c.getValue().isDirectory() ? null : c.getValue().getCompressedSize()));
        sizeColumn.setCellFactory(column -> new SizeCell());
        packedColumn.setCellFactory(column -> new SizeCell());
        modifiedColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                Formats.dateTime(c.getValue().getModifiedAt())));
        crcColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue() instanceof FileEntry file ? Formats.crc(file.getCrc32()) : ""));

        entryTable.setRowFactory(table -> {
            TableRow<ArchiveEntry> row = new TableRow<>() {
                @Override
                protected void updateItem(ArchiveEntry entry, boolean empty) {
                    super.updateItem(entry, empty);
                    getStyleClass().remove("folder-row");
                    if (!empty && entry != null && entry.isDirectory()) {
                        getStyleClass().add("folder-row");
                    }
                }
            };
            row.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2
                        && row.getItem() instanceof FolderEntry folder) {
                    selectFolder(folder);
                }
            });
            return row;
        });
        entryTable.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.DELETE && !deleteButton.isDisabled()) {
                onDelete();
            } else if (e.getCode() == KeyCode.ENTER
                    && entryTable.getSelectionModel().getSelectedItem() instanceof FolderEntry folder) {
                selectFolder(folder);
            } else if (e.getCode() == KeyCode.BACK_SPACE) {
                TreeItem<FolderEntry> current = folderTree.getSelectionModel().getSelectedItem();
                if (current != null && current.getParent() != null) {
                    folderTree.getSelectionModel().select(current.getParent());
                }
            }
        });
    }

    /** Комірка розміру: числове сортування, відображення в КБ/МБ. */
    private static final class SizeCell extends TableCell<ArchiveEntry, Long> {
        @Override
        protected void updateItem(Long value, boolean empty) {
            super.updateItem(value, empty);
            setText(empty || value == null ? null : Formats.size(value));
        }
    }

    private void showArchive(Archive opened) {
        showArchive(opened, "");
    }

    /** Показує архів і, якщо можливо, відкриває папку з заданим шляхом. */
    private void showArchive(Archive opened, String folderPath) {
        archive = opened;
        tabs.getSelectionModel().selectFirst();
        TreeItem<FolderEntry> root = buildTree(opened.getRoot());
        root.setExpanded(true);
        folderTree.setRoot(root);
        TreeItem<FolderEntry> target = folderPath.isEmpty() ? root
                : opened.getRoot().find(folderPath)
                .filter(FolderEntry.class::isInstance)
                .map(e -> findItem(root, (FolderEntry) e))
                .orElse(root);
        selectItem(target);
        stage.setTitle(ArchiverApp.NAME + " — " + opened.getName());
        updateCommands();
        showSummary();
    }

    private TreeItem<FolderEntry> buildTree(FolderEntry folder) {
        TreeItem<FolderEntry> item = new TreeItem<>(folder);
        folder.getChildren().stream()
                .filter(FolderEntry.class::isInstance)
                .map(FolderEntry.class::cast)
                .sorted(ENTRY_ORDER)
                .forEach(child -> item.getChildren().add(buildTree(child)));
        return item;
    }

    private void showFolder(FolderEntry folder) {
        if (folder == null) {
            entryTable.getItems().clear();
            return;
        }
        List<ArchiveEntry> entries = new ArrayList<>(folder.getChildren());
        entries.sort(ENTRY_ORDER);
        entryTable.setItems(FXCollections.observableArrayList(entries));
        entryTable.getSortOrder().clear();
    }

    /** Виділяє папку в дереві; таблиця оновлюється слухачем виділення. */
    private void selectFolder(FolderEntry folder) {
        TreeItem<FolderEntry> item = findItem(folderTree.getRoot(), folder);
        if (item != null) {
            selectItem(item);
        }
    }

    private void selectItem(TreeItem<FolderEntry> item) {
        for (TreeItem<FolderEntry> parent = item.getParent(); parent != null; parent = parent.getParent()) {
            parent.setExpanded(true);
        }
        folderTree.getSelectionModel().select(item);
        folderTree.scrollTo(Math.max(0, folderTree.getRow(item)));
    }

    private static TreeItem<FolderEntry> findItem(TreeItem<FolderEntry> item, FolderEntry folder) {
        if (item == null) {
            return null;
        }
        if (item.getValue() == folder) {
            return item;
        }
        for (TreeItem<FolderEntry> child : item.getChildren()) {
            TreeItem<FolderEntry> found = findItem(child, folder);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /** Шлях відкритої в дереві папки; порожній рядок — корінь архіву. */
    private String currentFolder() {
        TreeItem<FolderEntry> item = folderTree.getSelectionModel().getSelectedItem();
        return item == null ? "" : item.getValue().getRelativePath();
    }

    private List<String> selectedPaths() {
        return entryTable.getSelectionModel().getSelectedItems().stream()
                .map(ArchiveEntry::getRelativePath)
                .toList();
    }

    private void showSummary() {
        SizeStatisticsVisitor stats = facade.statistics(archive);
        tasks.status(String.format("%s · %s · файлів: %d, папок: %d · розмір: %s → %s",
                archive.getName(), archive.getFormat().displayName(),
                stats.getFileCount(), stats.getFolderCount(),
                Formats.size(stats.getTotalSize()), Formats.size(archive.getSize())));
    }

    // ---- Створення й відкриття ----

    @FXML
    private void onCreate() {
        createArchive(List.of());
    }

    private void createArchive(List<Path> sources) {
        Path folder = sources.isEmpty() ? facade.getSettings().getDefaultFolder() : null;
        new CreateArchiveDialogController(stage, facade::capabilities, this::openSettings, sources, folder,
                facade.getSettings().getCompressionLevel()).showAndWait().ifPresent(request -> {
            if (Files.exists(request.target()) && !Alerts.confirm(stage, "Файл уже існує",
                    request.target() + "\n\nЗамінити його новим архівом?")) {
                return;
            }
            tasks.run("Створення " + request.target().getFileName(), (listener, token) ->
                    facade.createArchive(request.target(), request.format(), request.sources(),
                            request.options(), listener, token), created -> {
                showArchive(created);
                if (request.partSize() > 0 && request.partSize() < created.getSize()) {
                    splitArchive(created, request.partSize(), SplitDialogController.partsFolder(created.getPath()));
                }
            });
        });
    }

    @FXML
    private void onOpen() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Відкрити архів");
        List<String> all = new ArrayList<>();
        for (ArchiveFormat format : ArchiveFormat.values()) {
            List<String> patterns = format.extensions().stream().map(ext -> "*" + ext).toList();
            all.addAll(patterns);
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    format.displayName() + " (" + String.join(", ", patterns) + ")", patterns));
        }
        chooser.getExtensionFilters().addFirst(new FileChooser.ExtensionFilter("Усі архіви", all));
        chooser.setInitialDirectory(initialDirectory());
        File file = chooser.showOpenDialog(stage);
        if (file != null) {
            openArchive(file.toPath());
        }
    }

    /** Відкриває архів у фоновому потоці й показує його вміст. */
    public void openArchive(Path path) {
        if (!Files.isRegularFile(path)) {
            Alerts.error(stage, "Не вдалося відкрити архів", "Файл не знайдено: " + path);
            return;
        }
        tasks.run("Відкриття " + path.getFileName(), (listener, token) -> facade.open(path), this::showArchive);
    }

    private boolean askPassword(PasswordRequiredException required) {
        return new PasswordDialogController(stage, required.archive(), required.isWrongPassword()).showAndWait()
                .map(password -> {
                    facade.setPassword(required.archive(), password);
                    return true;
                }).orElse(false);
    }

    private File initialDirectory() {
        Path dir = archive != null && archive.getPath().toAbsolutePath().getParent() != null
                ? archive.getPath().toAbsolutePath().getParent()
                : facade.getSettings().getDefaultFolder();
        return Files.isDirectory(dir) ? dir.toFile() : null;
    }

    private void refreshRecentMenu() {
        recentMenu.getItems().clear();
        List<Archive> recent = facade.recentArchives();
        if (recent.isEmpty()) {
            MenuItem empty = new MenuItem("(порожньо)");
            empty.setDisable(true);
            recentMenu.getItems().add(empty);
            return;
        }
        for (Archive item : recent) {
            MenuItem menuItem = new MenuItem(item.getPath().toString());
            menuItem.setMnemonicParsing(false);
            menuItem.setOnAction(e -> openArchive(item.getPath()));
            recentMenu.getItems().add(menuItem);
        }
    }

    @FXML
    private void onExit() {
        Platform.exit();
    }

    // ---- Зміна вмісту ----

    @FXML
    private void onAdd() {
        MenuItem files = new MenuItem("Файли…");
        files.setOnAction(e -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Додати файли в архів");
            List<File> chosen = chooser.showOpenMultipleDialog(stage);
            if (chosen != null) {
                addToArchive(chosen.stream().map(File::toPath).toList());
            }
        });
        MenuItem folder = new MenuItem("Папку…");
        folder.setOnAction(e -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Додати папку в архів");
            File dir = chooser.showDialog(stage);
            if (dir != null) {
                addToArchive(List.of(dir.toPath()));
            }
        });
        new ContextMenu(files, folder).show(addButton, Side.BOTTOM, 0, 0);
    }

    private void addToArchive(List<Path> sources) {
        Archive target = archive;
        String folder = currentFolder();
        tasks.run("Додавання в " + target.getName(), (listener, token) -> {
            facade.addEntries(target, sources, folder, listener, token);
            return target;
        }, updated -> showArchive(updated, folder));
    }

    @FXML
    private void onDelete() {
        List<String> selected = selectedPaths();
        if (selected.isEmpty()) {
            return;
        }
        String names = selected.size() <= 10 ? String.join("\n", selected)
                : String.join("\n", selected.subList(0, 10)) + "\n… і ще " + (selected.size() - 10);
        if (!Alerts.confirm(stage, "Видалити записів: " + selected.size() + "?",
                names + "\n\nЦю дію неможливо скасувати.")) {
            return;
        }
        Archive target = archive;
        String folder = currentFolder();
        tasks.run("Видалення з " + target.getName(), (listener, token) -> {
            facade.deleteEntries(target, selected, listener, token);
            return target;
        }, updated -> showArchive(updated, folder));
    }

    @FXML
    private void onExtract() {
        List<String> selected = selectedPaths();
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(selected.isEmpty() ? "Розпакувати весь архів у…"
                : "Розпакувати вибрані записи (" + selected.size() + ") у…");
        chooser.setInitialDirectory(initialDirectory());
        File dir = chooser.showDialog(stage);
        if (dir == null) {
            return;
        }
        Archive source = archive;
        Path destination = dir.toPath();
        tasks.run("Розпакування " + source.getName(), (listener, token) -> {
            facade.extract(source, selected, destination, listener, token);
            return destination;
        }, d -> tasks.status("Розпаковано в " + d));
    }

    @FXML
    private void onMetadata() {
        FormatCapabilities caps = facade.capabilities(archive.getFormat());
        List<String> selected = selectedPaths();
        new MetadataDialogController(stage, archive, facade.statistics(archive), caps, selected).showAndWait()
                .ifPresent(change -> {
                    Archive target = archive;
                    String folder = currentFolder();
                    tasks.run("Зміна метаданих " + target.getName(), (listener, token) -> {
                        facade.editMetadata(target, change, token);
                        return target;
                    }, updated -> showArchive(updated, folder));
                });
    }

    // ---- Перевірки ----

    @FXML
    private void onTest() {
        Archive target = archive;
        tasks.run("Тестування " + target.getName(),
                (listener, token) -> facade.test(target, listener, token),
                this::showTestResult);
    }

    private void showTestResult(TestResult result) {
        String message = result.message() == null || result.message().isBlank() ? "" : result.message();
        if (result.status() == TestStatus.OK) {
            tasks.status("Тестування: помилок не знайдено");
            Alerts.info(stage, "Архів цілий", message.isEmpty() ? "Помилок не знайдено." : message);
        } else if (result.status() == TestStatus.DAMAGED) {
            tasks.status("Тестування: пошкоджених записів — " + result.damagedEntries());
            Alerts.warning(stage, "Архів пошкоджено (записів: " + result.damagedEntries() + ")", message);
        } else {
            tasks.status("Тестування: помилка");
            Alerts.error(stage, "Не вдалося перевірити архів", message);
        }
    }

    @FXML
    private void onChecksum() {
        Archive target = archive;
        ChecksumDialogController[] dialog = new ChecksumDialogController[1];
        dialog[0] = new ChecksumDialogController(stage, target, facade, (algorithm, expected) ->
                tasks.run("Обчислення " + algorithm.displayName(),
                        (listener, token) -> facade.computeChecksum(target, algorithm, expected, listener, token),
                        record -> dialog[0].showResult(record), error -> dialog[0].showError(error)));
        // Не блокує головне вікно, щоб обчислення можна було скасувати в рядку стану.
        dialog[0].initModality(Modality.NONE);
        dialog[0].show();
    }

    // ---- Томи ----

    @FXML
    private void onSplit() {
        Archive target = archive;
        new SplitDialogController(stage, target).showAndWait().ifPresent(request ->
                splitArchive(target, request.partSize(), request.destination()));
    }

    private void splitArchive(Archive target, long partSize, Path destination) {
        tasks.run("Розбиття " + target.getName(),
                (listener, token) -> facade.split(target, partSize, destination, listener, token),
                parts -> Alerts.info(stage, "Архів розбито на частин: " + parts.size(),
                        destination + "\n\n" + String.join("\n", parts.stream().limit(20)
                                .map(p -> p.path().getFileName() + " — " + Formats.size(p.size()))
                                .toList()) + (parts.size() > 20 ? "\n…" : "")));
    }

    @FXML
    private void onMerge() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Виберіть будь-яку частину архіву");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("Частини архіву", "*.001", "*.z01", "*.zip", "*.part*.rar"),
                new FileChooser.ExtensionFilter("Усі файли", "*.*"));
        chooser.setInitialDirectory(initialDirectory());
        File volume = chooser.showOpenDialog(stage);
        if (volume == null) {
            return;
        }
        Path anyVolume = volume.toPath();
        if (VolumeSplitter.formatOf(anyVolume).isEmpty()) {
            Alerts.error(stage, "Невідомий формат", "Не вдалося визначити формат частини " + anyVolume.getFileName());
            return;
        }
        FileChooser save = new FileChooser();
        save.setTitle("Зберегти об'єднаний архів як");
        save.setInitialDirectory(anyVolume.toAbsolutePath().getParent().toFile());
        save.setInitialFileName("merged-" + VolumeSplitter.mergedName(anyVolume));
        File output = save.showSaveDialog(stage);
        if (output == null) {
            return;
        }
        tasks.run("Об'єднання частин", (listener, token) ->
                facade.merge(anyVolume, output.toPath(), listener, token), this::showArchive);
    }

    // ---- Перетягування файлів ----

    private void onDragOver(DragEvent e) {
        if (e.getDragboard().hasFiles() && !tasks.isBusy()) {
            e.acceptTransferModes(TransferMode.COPY);
            if (!stage.getScene().getRoot().getStyleClass().contains("drop-target")) {
                stage.getScene().getRoot().getStyleClass().add("drop-target");
            }
        }
        e.consume();
    }

    /**
     * Один файл архіву відкривається; інші файли додаються у відкриту папку архіву,
     * а якщо архів не відкрито чи його не можна змінювати — пропонується створити новий.
     */
    private void onDragDropped(DragEvent e) {
        stage.getScene().getRoot().getStyleClass().remove("drop-target");
        if (!e.getDragboard().hasFiles() || tasks.isBusy()) {
            e.setDropCompleted(false);
            e.consume();
            return;
        }
        List<Path> files = e.getDragboard().getFiles().stream().map(File::toPath).toList();
        e.setDropCompleted(true);
        e.consume();
        // Діалоги відкриваємо після завершення обробки події перетягування.
        Platform.runLater(() -> handleDrop(files));
    }

    private void handleDrop(List<Path> files) {
        boolean singleArchive = files.size() == 1 && Files.isRegularFile(files.getFirst())
                && ArchiveFormat.fromFileName(files.getFirst().getFileName().toString()).isPresent();
        boolean modifiable = archive != null && facade.capabilities(archive.getFormat()).modify();
        if (singleArchive && !modifiable) {
            openArchive(files.getFirst());
        } else if (singleArchive) {
            ButtonChoice choice = askArchiveDrop(files.getFirst());
            switch (choice) {
                case OPEN -> openArchive(files.getFirst());
                case ADD -> addToArchive(files);
                case CANCEL -> { }
            }
        } else if (modifiable) {
            addToArchive(files);
        } else {
            createArchive(files);
        }
    }

    private enum ButtonChoice { OPEN, ADD, CANCEL }

    private ButtonChoice askArchiveDrop(Path file) {
        ButtonType open = new ButtonType("Відкрити");
        ButtonType add = new ButtonType("Додати в " + archive.getName());
        ButtonType cancel = new ButtonType("Скасувати",
                ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = new Alert(
                Alert.AlertType.CONFIRMATION, "", open, add, cancel);
        alert.initOwner(stage);
        alert.setTitle("Перетягнуто архів");
        alert.setHeaderText(file.getFileName() + " — відкрити його чи додати у поточний архів?");
        ButtonType answer = alert.showAndWait().orElse(cancel);
        return answer == open ? ButtonChoice.OPEN : answer == add ? ButtonChoice.ADD : ButtonChoice.CANCEL;
    }

    // ---- Мережа, історія, налаштування ----

    @FXML
    private void onShare() {
        Archive target = archive;
        if (facade.isShared(target)) {
            if (Alerts.confirm(stage, "Закрити доступ до " + target.getName() + "?",
                    "Інші вузли більше не зможуть завантажити цей архів.")) {
                tasks.run("Закриття доступу", (listener, token) -> {
                    facade.unshare(target);
                    return target;
                }, a -> shareChanged());
            }
            return;
        }
        tasks.run("Надання доступу до " + target.getName(), (listener, token) -> facade.share(target),
                s -> shareChanged());
    }

    private void shareChanged() {
        networkController.refreshShared();
        updateCommands();
    }

    @FXML
    private void onHistory() {
        Views.window(stage, "Історія операцій", Views.load("history.fxml", new HistoryController(facade))).show();
    }

    @FXML
    private void onSettings() {
        openSettings(stage);
    }

    private void openSettings(Window owner) {
        Views.window(owner, "Налаштування", Views.load("settings.fxml", new SettingsController(facade, () -> {
            networkController.restart();
            updateCommands();
        }))).showAndWait();
    }

    /** Запускає P2P-вузол після показу вікна. */
    public void startNetwork() {
        networkController.restart();
    }

    /** Зупиняє P2P-вузол під час закриття програми. */
    public void shutdown() {
        networkController.close();
    }
}
