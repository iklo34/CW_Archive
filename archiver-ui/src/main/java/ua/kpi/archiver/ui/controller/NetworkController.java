package ua.kpi.archiver.ui.controller;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.stage.DirectoryChooser;
import javafx.stage.Window;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;
import ua.kpi.archiver.core.service.OperationJournal;
import ua.kpi.archiver.core.security.PasswordRequiredException;
import ua.kpi.archiver.ui.Alerts;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.p2p.PeerNode;
import ua.kpi.archiver.ui.Formats;
import ua.kpi.archiver.ui.TaskRunner;

import java.io.File;
import java.io.IOException;
import java.net.BindException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Вкладка «Мережа»: знайдені вузли, їхні архіви й власні спільні архіви (ФВ-13 – ФВ-16). */
public class NetworkController {

    private final ArchiveManagerFacade facade;
    private TaskRunner tasks;
    private Supplier<Window> owner;
    private Consumer<Archive> onDownloaded;
    private Runnable onShareChanged;
    private PeerNode node;
    private boolean closed;

    @FXML private Label nodeLabel;
    @FXML private Label remoteLabel;
    @FXML private ListView<Peer> peerList;
    @FXML private TableView<RemoteArchive> remoteTable;
    @FXML private TableColumn<RemoteArchive, String> remoteNameColumn;
    @FXML private TableColumn<RemoteArchive, String> remoteSizeColumn;
    @FXML private TableColumn<RemoteArchive, String> remoteShaColumn;
    @FXML private ListView<ArchiveManagerFacade.SharedEntry> sharedList;
    @FXML private Button refreshButton;
    @FXML private Button downloadButton;
    @FXML private Button unshareButton;

    public NetworkController(ArchiveManagerFacade facade) {
        this.facade = facade;
    }

    @FXML
    private void initialize() {
        peerList.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Peer peer, boolean empty) {
                super.updateItem(peer, empty);
                setText(empty || peer == null ? null : (peer.online() ? "● " : "○ ") + peer.name()
                        + "  " + peer.ipAddress() + (peer.online() ? "" : " (не в мережі)"));
            }
        });
        peerList.getSelectionModel().selectedItemProperty().addListener((obs, old, peer) -> loadRemote(peer));
        remoteNameColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().name()));
        remoteSizeColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(Formats.size(c.getValue().size())));
        remoteShaColumn.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().sha256()));
        sharedList.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(ArchiveManagerFacade.SharedEntry entry, boolean empty) {
                super.updateItem(entry, empty);
                setText(empty || entry == null ? null : entry.archive().getPath()
                        + "  (з " + Formats.dateTime(entry.shared().sharedAt()) + ")");
            }
        });
        refreshButton.disableProperty().bind(peerList.getSelectionModel().selectedItemProperty().isNull());
        refreshShared();
    }

    void attach(TaskRunner tasks, Supplier<Window> owner, Consumer<Archive> onDownloaded, Runnable onShareChanged) {
        this.tasks = tasks;
        this.owner = owner;
        this.onDownloaded = onDownloaded;
        this.onShareChanged = onShareChanged;
        downloadButton.disableProperty().bind(tasks.busyProperty()
                .or(remoteTable.getSelectionModel().selectedItemProperty().isNull()));
        unshareButton.disableProperty().bind(tasks.busyProperty()
                .or(sharedList.getSelectionModel().selectedItemProperty().isNull()));
    }

    // ---- Життєвий цикл вузла ----

    /** Запускає вузол або перезапускає його з новими налаштуваннями. */
    void restart() {
        nodeLabel.setText("Запуск вузла…");
        peerList.getItems().clear();
        Thread.ofVirtual().name("p2p-start").start(() -> {
            String text;
            try {
                text = startNode();
            } catch (BindException e) {
                text = "Мережу не запущено: порт зайнятий. Змініть порти в налаштуваннях.";
            } catch (IOException | RuntimeException e) {
                text = "Мережу не запущено: " + OperationJournal.describe(e);
            }
            String message = text;
            Platform.runLater(() -> nodeLabel.setText(message));
        });
    }

    private synchronized String startNode() throws IOException {
        stopNode();
        if (closed) {
            return "";
        }
        node = PeerNode.start(facade, peers -> Platform.runLater(() -> showPeers(peers)));
        return "Ваш вузол: " + facade.getSettings().getPeerName() + " (TCP " + node.tcpPort()
                + ", UDP " + node.udpPort() + ")";
    }

    synchronized void close() {
        closed = true;
        stopNode();
    }

    private void stopNode() {
        if (node != null) {
            node.close();
            node = null;
        }
    }

    // ---- Вузли й архіви ----

    private void showPeers(List<Peer> peers) {
        Peer selected = peerList.getSelectionModel().getSelectedItem();
        peerList.getItems().setAll(peers);
        if (selected != null) {
            peers.stream().filter(p -> p.peerId().equals(selected.peerId())).findFirst()
                    .ifPresent(p -> peerList.getSelectionModel().select(p));
        }
    }

    @FXML
    private void onRefresh() {
        loadRemote(peerList.getSelectionModel().getSelectedItem());
    }

    private void loadRemote(Peer peer) {
        remoteTable.getItems().clear();
        if (peer == null) {
            remoteLabel.setText("Виберіть вузол");
            return;
        }
        if (!peer.online()) {
            remoteLabel.setText("Вузол " + peer.name() + " зараз не в мережі");
            return;
        }
        remoteLabel.setText("Отримання списку архівів…");
        Thread.ofVirtual().name("p2p-list").start(() -> {
            try {
                List<RemoteArchive> archives = facade.remoteArchives(peer);
                Platform.runLater(() -> showRemote(peer, archives, archives.isEmpty()
                        ? "Вузол не надав жодного архіву" : "Архіви вузла " + peer.name()));
            } catch (IOException | RuntimeException e) {
                Platform.runLater(() -> showRemote(peer, List.of(), OperationJournal.describe(e)));
            }
        });
    }

    /** Показує відповідь, якщо користувач досі дивиться на той самий вузол. */
    private void showRemote(Peer peer, List<RemoteArchive> archives, String text) {
        Peer selected = peerList.getSelectionModel().getSelectedItem();
        if (selected != null && selected.peerId().equals(peer.peerId())) {
            remoteTable.getItems().setAll(archives);
            remoteLabel.setText(text);
        }
    }

    @FXML
    private void onDownload() {
        Peer peer = peerList.getSelectionModel().getSelectedItem();
        RemoteArchive remote = remoteTable.getSelectionModel().getSelectedItem();
        if (peer == null || remote == null) {
            return;
        }
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Зберегти " + remote.name() + " у…");
        Path folder = facade.getSettings().getDownloadFolder();
        if (Files.isDirectory(folder)) {
            chooser.setInitialDirectory(folder.toFile());
        }
        File dir = chooser.showDialog(owner.get());
        if (dir != null) {
            tasks.run("Завантаження " + remote.name(), (listener, token) ->
                    facade.download(peer, remote, dir.toPath(), listener, token), onDownloaded, error -> {
                if (error instanceof PasswordRequiredException required) {
                    // Файл уже завантажено: повторюється лише відкриття.
                    tasks.run("Відкриття " + required.archive().getFileName(),
                            (listener, token) -> facade.open(required.archive()), onDownloaded);
                } else if (!(error instanceof CancellationException)) {
                    Alerts.error(owner.get(), "Завантаження " + remote.name() + ": не вдалося виконати", error);
                }
            });
        }
    }

    // ---- Власні спільні архіви ----

    void refreshShared() {
        sharedList.getItems().setAll(facade.sharedArchives());
    }

    @FXML
    private void onUnshare() {
        ArchiveManagerFacade.SharedEntry entry = sharedList.getSelectionModel().getSelectedItem();
        tasks.run("Закриття доступу", (listener, token) -> {
            facade.unshare(entry.archive());
            return entry;
        }, e -> {
            refreshShared();
            onShareChanged.run();
        });
    }
}
