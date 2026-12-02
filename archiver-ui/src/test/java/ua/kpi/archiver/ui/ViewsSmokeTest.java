package ua.kpi.archiver.ui;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeView;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.facade.ArchiveManagerFacade;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.repository.Database;
import ua.kpi.archiver.ui.controller.HistoryController;
import ua.kpi.archiver.ui.controller.MainController;
import ua.kpi.archiver.ui.controller.NetworkController;
import ua.kpi.archiver.ui.controller.SettingsController;
import ua.kpi.archiver.ui.controller.ChecksumDialogController;
import ua.kpi.archiver.ui.controller.CreateArchiveDialogController;
import ua.kpi.archiver.ui.controller.MetadataDialogController;
import ua.kpi.archiver.ui.controller.PasswordDialogController;
import ua.kpi.archiver.ui.controller.SplitDialogController;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Перевіряє, що головне вікно відкриває архів, вмикає доречні команди, а діалоги будуються для реального архіву. Пропускається без графічного середовища.
 */
class ViewsSmokeTest {

    private static boolean started;

    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> { });
            started = true;
        } catch (IllegalStateException alreadyStarted) {
            started = true;
        } catch (RuntimeException | UnsatisfiedLinkError noDisplay) {
            started = false;
        }
    }

    @Test
    void mainWindowOpensArchiveAndDialogsBuild(@TempDir Path dir) throws Exception {
        assumeTrue(started, "Немає графічного середовища");
        ArchiveManagerFacade facade = new ArchiveManagerFacade(Database.open(dir.resolve("db/archiver.db")));
        facade.getSettings().setPeerName("Мій ПК");
        facade.getSettings().setDefaultFolder(dir);
        facade.getSettings().setDownloadFolder(dir);
        Path source = Files.createDirectories(dir.resolve("Курсова"));
        Files.writeString(source.resolve("записка.txt"), "hello ".repeat(20_000));
        Files.writeString(source.resolve("схема.sql"), "SELECT 1;".repeat(300));
        Files.writeString(Files.createDirectories(source.resolve("docs")).resolve("опис.md"), "# Опис");
        Archive archive = facade.createArchive(dir.resolve("Курсова.zip"), ArchiveFormat.ZIP, List.of(source),
                CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE);
        facade.share(archive);
        facade.test(archive, ProgressListener.NONE, CancellationToken.NONE);

        FXMLLoader loader = Views.loader("main.fxml");
        loader.setControllerFactory(type -> type == NetworkController.class
                ? new NetworkController(facade) : new MainController(facade));
        Stage stage = onFxThread(() -> {
            Parent root = loader.load();
            Stage window = new Stage();
            Scene scene = new Scene(root, 1100, 700);
            scene.getStylesheets().add(ArchiverApp.class.getResource("css/app.css").toExternalForm());
            window.setScene(scene);
            MainController controller = loader.getController();
            controller.attach(window);
            window.show();
            controller.openArchive(archive.getPath());
            return window;
        });

        TableView<?> table = (TableView<?>) loader.getNamespace().get("entryTable");
        TreeView<?> tree = (TreeView<?>) loader.getNamespace().get("folderTree");
        long deadline = System.currentTimeMillis() + 10_000;
        while (onFxThread(() -> table.getItems().isEmpty()) && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
        onFxThread(() -> {
            assertEquals(1, table.getItems().size());
            assertEquals("Архіватор — Курсова.zip", stage.getTitle());
            tree.getRoot().getChildren().getFirst().setExpanded(true);
            tree.getSelectionModel().select(1);
            assertEquals(3, table.getItems().size());
            assertFalse(((Button) loader.getNamespace().get("addButton")).isDisabled());
            assertTrue(((Button) loader.getNamespace().get("deleteButton")).isDisabled(), "нічого не вибрано");
            table.getSelectionModel().select(0);
            assertFalse(((Button) loader.getNamespace().get("deleteButton")).isDisabled());
            return null;
        });
        // Даємо таблиці відмалювати рядки перед знімком.
        Thread.sleep(300);
        onFxThread(() -> {
            snapshot(stage.getScene(), "main");
            ((TabPane) loader.getNamespace().get("tabs")).getSelectionModel().select(1);
            snapshot(stage.getScene(), "network");
            snapshot(new CreateArchiveDialogController(stage, facade::capabilities, w -> { }, List.of(source), dir, 6)
                    .getDialogPane().getScene(), "create");
            ChecksumDialogController checksum = new ChecksumDialogController(stage, archive, facade, (a, e) -> { });
            snapshot(checksum.getDialogPane().getScene(), "checksum");
            snapshot(new SplitDialogController(stage, archive).getDialogPane().getScene(), "split");
            snapshot(new MetadataDialogController(stage, archive, facade.statistics(archive),
                    facade.capabilities(ArchiveFormat.ZIP), List.of()).getDialogPane().getScene(), "metadata");
            snapshot(new PasswordDialogController(stage, archive.getPath(), false).getDialogPane().getScene(), "password");
            Parent history = Views.load("history.fxml", new HistoryController(facade));
            snapshot(Views.window(stage, "Історія", history).getScene(), "history");
            Parent settings = Views.load("settings.fxml", new SettingsController(facade, () -> { }));
            snapshot(Views.window(stage, "Налаштування", settings).getScene(), "settings");
            stage.close();
            return null;
        });
    }

    /** З {@code -Dscreenshots=папка} зберігає зображення для інструкції користувача. */
    private static void snapshot(Scene scene, String name) throws Exception {
        String folder = System.getProperty("screenshots");
        if (folder == null) {
            return;
        }
        WritableImage image = scene.snapshot(null);
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                out.setRGB(x, y, image.getPixelReader().getArgb(x, y));
            }
        }
        Files.createDirectories(Path.of(folder));
        ImageIO.write(out, "png", Path.of(folder, name + ".png").toFile());
    }

    private static <T> T onFxThread(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        try {
            return task.get(30, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw (Exception) e.getCause();
        }
    }
}
