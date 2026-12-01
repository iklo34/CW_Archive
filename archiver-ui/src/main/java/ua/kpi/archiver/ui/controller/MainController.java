package ua.kpi.archiver.ui.controller;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.input.MouseButton;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.Window;
import ua.kpi.archiver.core.facade.ArchiveManagerFacade;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.visitor.SizeStatisticsVisitor;
import ua.kpi.archiver.ui.Formats;
import ua.kpi.archiver.ui.TaskRunner;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Контролер головного вікна: панель інструментів, дерево папок архіву й таблиця записів. */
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
    @FXML private TabPane tabs;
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

    public MainController(ArchiveManagerFacade facade) {
        this.facade = facade;
    }

    @FXML
    private void initialize() {
        tasks = new TaskRunner(statusLabel, progressBar, cancelButton, this::window);
        setUpTree();
        setUpTable();
        recentMenu.setOnShowing(e -> refreshRecentMenu());
        refreshRecentMenu();
    }

    /** Прив'язує контролер до вікна після завантаження FXML. */
    public void attach(Stage stage) {
        this.stage = stage;
    }

    private Window window() {
        return stage;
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
    }

    /** Комірка розміру: числове сортування, відображення в КБ/МБ. */
    private static final class SizeCell extends javafx.scene.control.TableCell<ArchiveEntry, Long> {
        @Override
        protected void updateItem(Long value, boolean empty) {
            super.updateItem(value, empty);
            setText(empty || value == null ? null : Formats.size(value));
        }
    }

    private void showArchive(Archive opened) {
        archive = opened;
        TreeItem<FolderEntry> root = buildTree(opened.getRoot());
        root.setExpanded(true);
        folderTree.setRoot(root);
        folderTree.getSelectionModel().select(root);
        stage.setTitle("Архіватор — " + opened.getName());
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
            for (TreeItem<FolderEntry> parent = item.getParent(); parent != null; parent = parent.getParent()) {
                parent.setExpanded(true);
            }
            folderTree.getSelectionModel().select(item);
            folderTree.scrollTo(folderTree.getRow(item));
        }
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

    private void showSummary() {
        SizeStatisticsVisitor stats = new SizeStatisticsVisitor();
        archive.accept(stats);
        tasks.status(String.format("%s · %s · файлів: %d, папок: %d · розмір: %s → %s",
                archive.getName(), archive.getFormat().displayName(),
                stats.getFileCount(), stats.getFolderCount(),
                Formats.size(stats.getTotalSize()), Formats.size(archive.getSize())));
    }

    // ---- Відкриття ----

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
        if (archive != null && archive.getPath().getParent() != null) {
            chooser.setInitialDirectory(archive.getPath().getParent().toFile());
        }
        File file = chooser.showOpenDialog(stage);
        if (file != null) {
            openArchive(file.toPath());
        }
    }

    /** Відкриває архів у фоновому потоці й показує його вміст. */
    public void openArchive(Path path) {
        if (!Files.isRegularFile(path)) {
            ua.kpi.archiver.ui.Alerts.error(stage, "Не вдалося відкрити архів", "Файл не знайдено: " + path);
            return;
        }
        tasks.run("Відкриття " + path.getFileName(), (listener, token) -> facade.open(path), this::showArchive);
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

    // ---- Команди, що реалізуються в наступних кроках ----

    @FXML private void onCreate() { notReady(); }
    @FXML private void onAdd() { notReady(); }
    @FXML private void onDelete() { notReady(); }
    @FXML private void onExtract() { notReady(); }
    @FXML private void onTest() { notReady(); }
    @FXML private void onChecksum() { notReady(); }
    @FXML private void onSplit() { notReady(); }
    @FXML private void onMerge() { notReady(); }
    @FXML private void onShare() { notReady(); }
    @FXML private void onMetadata() { notReady(); }
    @FXML private void onHistory() { notReady(); }
    @FXML private void onSettings() { notReady(); }

    private void notReady() {
        tasks.status("Команда ще не реалізована");
    }
}
