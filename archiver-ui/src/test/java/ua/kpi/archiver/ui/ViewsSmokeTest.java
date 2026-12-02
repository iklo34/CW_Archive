package ua.kpi.archiver.ui;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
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
import ua.kpi.archiver.ui.dialog.ChecksumDialog;
import ua.kpi.archiver.ui.dialog.CreateArchiveDialog;
import ua.kpi.archiver.ui.dialog.MetadataDialog;
import ua.kpi.archiver.ui.dialog.SplitDialog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Перевіряє, що головне вікно завантажується з FXML (усі обробники й поля зв'язані)
 * і що діалоги будуються для реального архіву. Пропускається без графічного середовища.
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
    void mainWindowAndDialogsBuild(@TempDir Path dir) throws Exception {
        assumeTrue(started, "Немає графічного середовища");
        ArchiveManagerFacade facade = new ArchiveManagerFacade(Database.open(dir.resolve("db/archiver.db")));
        Path source = Files.writeString(dir.resolve("a.txt"), "hello ".repeat(1000));
        Archive archive = facade.createArchive(dir.resolve("test.zip"), ArchiveFormat.ZIP, List.of(source),
                CreateOptions.defaults(), ProgressListener.NONE, CancellationToken.NONE);

        onFxThread(() -> {
            FXMLLoader loader = Views.loader("main.fxml");
            loader.setControllerFactory(type -> type == NetworkController.class
                    ? new NetworkController(facade) : new MainController(facade));
            Parent root = loader.load();
            Stage stage = new Stage();
            stage.setScene(new Scene(root));
            MainController controller = loader.getController();
            controller.attach(stage);
            assertNotNull(controller);

            var caps = new EnumMap<ArchiveFormat, ua.kpi.archiver.core.format.FormatCapabilities>(ArchiveFormat.class);
            for (ArchiveFormat f : ArchiveFormat.values()) {
                caps.put(f, facade.capabilities(f));
            }
            assertNotNull(new CreateArchiveDialog(stage, caps, List.of(source), dir, 6).getDialogPane());
            assertNotNull(new ChecksumDialog(stage, archive).getDialogPane());
            assertNotNull(new SplitDialog(stage, archive).getDialogPane());
            assertNotNull(new MetadataDialog(stage, archive, facade.statistics(archive),
                    facade.capabilities(ArchiveFormat.ZIP), List.of()).getDialogPane());
            Parent history = Views.load("history.fxml", new HistoryController(facade));
            Parent settings = Views.load("settings.fxml", new SettingsController(facade, () -> { }));
            assertNotNull(history);
            assertNotNull(settings);
            return null;
        });
    }

    private interface FxAction {
        Object run() throws Exception;
    }

    private static void onFxThread(FxAction action) throws Exception {
        CompletableFuture<Object> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                result.complete(action.run());
            } catch (Throwable e) {
                result.completeExceptionally(e);
            }
        });
        try {
            result.get(30, TimeUnit.SECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception ex) {
                throw ex;
            }
            throw e;
        }
    }
}
