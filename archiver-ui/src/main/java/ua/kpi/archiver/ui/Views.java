package ua.kpi.archiver.ui;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;

public final class Views {

    private Views() {
    }

    public static FXMLLoader loader(String fxml) {
        return new FXMLLoader(Objects.requireNonNull(Views.class.getResource("fxml/" + fxml), fxml));
    }

    public static <T> T load(String fxml, Object controller) {
        FXMLLoader loader = loader(fxml);
        loader.setController(controller);
        try {
            return loader.load();
        } catch (IOException e) {
            throw new UncheckedIOException("Не вдалося завантажити " + fxml, e);
        }
    }

    public static Stage window(Window owner, String title, Parent root) {
        Stage stage = new Stage();
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(title);
        Scene scene = new Scene(root);
        scene.getStylesheets().addAll(owner.getScene().getStylesheets());
        stage.setScene(scene);
        return stage;
    }
}
