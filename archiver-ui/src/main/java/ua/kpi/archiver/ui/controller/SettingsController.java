package ua.kpi.archiver.ui.controller;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import ua.kpi.archiver.core.engine.ToolPaths;
import ua.kpi.archiver.core.service.AppSettings;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Вікно «Налаштування» (ФВ-17): папки, рівень стиснення, порти й шляхи до утиліт. */
public class SettingsController {

    private final ArchiveManagerFacade facade;
    private final Runnable onSaved;

    @FXML private TextField defaultFolder;
    @FXML private TextField downloadFolder;
    @FXML private Slider level;
    @FXML private TextField peerName;
    @FXML private TextField tcpPort;
    @FXML private TextField udpPort;
    @FXML private TextField rar;
    @FXML private TextField unrar;
    @FXML private TextField ace;
    @FXML private TextField unace;
    @FXML private Label errorLabel;

    public SettingsController(ArchiveManagerFacade facade, Runnable onSaved) {
        this.facade = facade;
        this.onSaved = onSaved;
    }

    @FXML
    private void initialize() {
        AppSettings s = facade.getSettings();
        defaultFolder.setText(s.getDefaultFolder().toString());
        downloadFolder.setText(s.getDownloadFolder().toString());
        level.setValue(s.getCompressionLevel());
        peerName.setText(s.getPeerName());
        tcpPort.setText(Integer.toString(s.getTcpPort()));
        udpPort.setText(Integer.toString(s.getUdpPort()));
        ToolPaths own = s.getToolPaths();
        ToolPaths found = ToolPaths.detect();
        showTool(rar, own.rar(), found.rar());
        showTool(unrar, own.unrar(), found.unrar());
        showTool(ace, own.ace(), found.ace());
        showTool(unace, own.unace(), found.unace());
    }

    private static void showTool(TextField field, Path own, Path found) {
        field.setText(own == null ? "" : own.toString());
        field.setPromptText(found == null ? "не знайдено" : "автоматично: " + found);
    }

    @FXML
    private void onSave() {
        try {
            // Спершу перевіряються всі поля, щоб не зберегти налаштування частково.
            Path folder = folder(defaultFolder);
            Path downloads = folder(downloadFolder);
            int tcp = port(tcpPort, "TCP");
            int udp = port(udpPort, "UDP");
            ToolPaths tools = new ToolPaths(file(rar), file(unrar), file(unace), file(ace));

            AppSettings s = facade.getSettings();
            s.setDefaultFolder(folder);
            s.setDownloadFolder(downloads);
            s.setCompressionLevel((int) Math.round(level.getValue()));
            s.setPeerName(peerName.getText());
            s.setTcpPort(tcp);
            s.setUdpPort(udp);
            s.setToolPaths(tools);
        } catch (InvalidPathException e) {
            errorLabel.setText("Некоректний шлях: " + e.getInput());
            return;
        } catch (IllegalArgumentException e) {
            errorLabel.setText(e.getMessage());
            return;
        }
        facade.reloadTools();
        onSaved.run();
        onCancel();
    }

    @FXML
    private void onCancel() {
        errorLabel.getScene().getWindow().hide();
    }

    @FXML
    private void onBrowseDefault() {
        browseFolder(defaultFolder);
    }

    @FXML
    private void onBrowseDownload() {
        browseFolder(downloadFolder);
    }

    @FXML
    private void onBrowseRar() {
        browseFile(rar);
    }

    @FXML
    private void onBrowseUnrar() {
        browseFile(unrar);
    }

    @FXML
    private void onBrowseAce() {
        browseFile(ace);
    }

    @FXML
    private void onBrowseUnace() {
        browseFile(unace);
    }

    private void browseFolder(TextField field) {
        File dir = new DirectoryChooser().showDialog(field.getScene().getWindow());
        if (dir != null) {
            field.setText(dir.getPath());
        }
    }

    private void browseFile(TextField field) {
        File file = new FileChooser().showOpenDialog(field.getScene().getWindow());
        if (file != null) {
            field.setText(file.getPath());
        }
    }

    private static Path folder(TextField field) {
        String text = field.getText().strip();
        if (text.isEmpty()) {
            return null;
        }
        Path path = Path.of(text);
        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException("Папки не існує: " + path);
        }
        return path;
    }

    private static Path file(TextField field) {
        String text = field.getText().strip();
        if (text.isEmpty()) {
            return null;
        }
        Path path = Path.of(text);
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("Файл не знайдено: " + path);
        }
        return path;
    }

    private static int port(TextField field, String name) {
        try {
            int port = Integer.parseInt(field.getText().strip());
            if (port >= 1024 && port <= 65535) {
                return port;
            }
        } catch (NumberFormatException e) {
            // Повідомлення нижче однакове для нечислових і завеликих значень.
        }
        throw new IllegalArgumentException("Порт " + name + " має бути числом від 1024 до 65535");
    }
}
