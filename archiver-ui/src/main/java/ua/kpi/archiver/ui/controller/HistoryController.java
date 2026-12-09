package ua.kpi.archiver.ui.controller;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.fxml.FXML;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import ua.kpi.archiver.core.service.ArchiveManagerFacade;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.Direction;
import ua.kpi.archiver.core.model.OperationLog;
import ua.kpi.archiver.core.model.OperationStatus;
import ua.kpi.archiver.core.model.OperationType;
import ua.kpi.archiver.core.model.TransferSession;
import ua.kpi.archiver.ui.Formats;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** Вікно «Історія операцій»: журнал (ФВ-11) і сеанси передачі архівів. */
public class HistoryController {

    private static final int LIMIT = 500;

    private final ArchiveManagerFacade facade;
    private final Map<Long, String> archiveNames = new HashMap<>();

    @FXML private TableView<OperationLog> logTable;
    @FXML private TableView<TransferSession> transferTable;

    public HistoryController(ArchiveManagerFacade facade) {
        this.facade = facade;
    }

    @FXML
    private void initialize() {
        addColumn(logTable, "Час", 130, l -> Formats.dateTime(l.startedAt()));
        addColumn(logTable, "Операція", 140, l -> operation(l.type()));
        addColumn(logTable, "Архів", 160, l -> archiveName(l.archiveId()));
        addColumn(logTable, "Результат", 100, l -> status(l.status()));
        addColumn(logTable, "Подробиці", 380, l -> l.details() == null ? "" : l.details());
        addColumn(transferTable, "Час", 130, t -> Formats.dateTime(t.startedAt()));
        addColumn(transferTable, "Напрям", 120, t -> t.direction() == Direction.DOWNLOAD ? "Завантаження" : "Віддача");
        addColumn(transferTable, "Архів", 260, t -> archiveName(t.archiveId()));
        addColumn(transferTable, "Передано", 100, t -> Formats.size(t.bytesTransferred()));
        addColumn(transferTable, "Результат", 100, t -> status(t.status()));
        onRefresh();
    }

    @FXML
    private void onRefresh() {
        logTable.getItems().setAll(facade.history(LIMIT));
        transferTable.getItems().setAll(facade.transferHistory(LIMIT));
    }

    private String archiveName(Long id) {
        return id == null ? "" : archiveNames.computeIfAbsent(id,
                key -> facade.findArchive(key).map(Archive::getName).orElse(""));
    }

    private static <T> void addColumn(TableView<T> table, String title, double width, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(c -> new ReadOnlyStringWrapper(value.apply(c.getValue())));
        table.getColumns().add(column);
    }

    private static String operation(OperationType type) {
        return switch (type) {
            case CREATE -> "Створення";
            case OPEN -> "Відкриття";
            case ADD -> "Додавання";
            case DELETE -> "Видалення";
            case EXTRACT -> "Розпакування";
            case EDIT_METADATA -> "Зміна метаданих";
            case TEST -> "Тестування";
            case CHECKSUM -> "Контрольна сума";
            case SPLIT -> "Розбиття";
            case MERGE -> "Об'єднання";
            case SHARE -> "Спільний доступ";
            case DOWNLOAD -> "Завантаження";
        };
    }

    private static String status(OperationStatus status) {
        return switch (status) {
            case IN_PROGRESS -> "Виконується";
            case SUCCESS -> "Успішно";
            case FAILED -> "Помилка";
            case CANCELLED -> "Скасовано";
        };
    }
}
