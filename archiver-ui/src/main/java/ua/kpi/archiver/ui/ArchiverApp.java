package ua.kpi.archiver.ui;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;
import ua.kpi.archiver.ui.controller.MainController;
import ua.kpi.archiver.ui.controller.NetworkController;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Головний клас JavaFX-застосунку: створює фасад і відкриває головне вікно. */
public class ArchiverApp extends Application {

    /** Назва застосунку, що показується користувачу. */
    public static final String NAME = "АрхіФакс";

    private ArchiveManagerFacade facade;
    private MainController controller;

    @Override
    public void init() {
        // Службові повідомлення Flyway не потрібні користувачу.
        Logger.getLogger("org.flywaydb").setLevel(Level.WARNING);
        facade = ArchiveManagerFacade.openDefault();
    }

    @Override
    public void start(Stage stage) throws IOException {
        FXMLLoader loader = Views.loader("main.fxml");
        loader.setControllerFactory(type -> type == NetworkController.class
                ? new NetworkController(facade) : new MainController(facade));
        Parent root = loader.load();
        controller = loader.getController();

        Scene scene = new Scene(root, 1100, 700);
        scene.getStylesheets().add(Objects.requireNonNull(
                ArchiverApp.class.getResource("css/app.css")).toExternalForm());
        stage.setScene(scene);
        stage.setTitle(NAME);
        stage.setMinWidth(800);
        stage.setMinHeight(500);
        controller.attach(stage);
        stage.show();
        controller.startNetwork();

        List<String> args = getParameters().getUnnamed();
        if (!args.isEmpty()) {
            controller.openArchive(Path.of(args.getFirst()));
        }
    }

    @Override
    public void stop() {
        if (controller != null) {
            controller.shutdown();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
