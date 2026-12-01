package ua.kpi.archiver.ui;

import javafx.fxml.FXMLLoader;

import java.util.Objects;

/** Завантаження FXML-представлень з {@code resources/ua/kpi/archiver/ui/fxml}. */
public final class Views {

    private Views() {
    }

    public static FXMLLoader loader(String fxml) {
        return new FXMLLoader(Objects.requireNonNull(Views.class.getResource("fxml/" + fxml), fxml));
    }
}
