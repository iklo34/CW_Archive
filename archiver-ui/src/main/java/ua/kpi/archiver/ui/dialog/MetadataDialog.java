package ua.kpi.archiver.ui.dialog;

import javafx.beans.binding.Bindings;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Dialog;
import javafx.scene.control.Separator;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Window;
import ua.kpi.archiver.core.format.FormatCapabilities;
import ua.kpi.archiver.core.format.MetadataChange;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.visitor.SizeStatisticsVisitor;
import ua.kpi.archiver.ui.Formats;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Властивості архіву й редагування метаданих (ФВ-06): коментар архіву, дата зміни
 * та POSIX-права вибраних записів (або всіх, якщо нічого не вибрано).
 */
public final class MetadataDialog extends Dialog<MetadataChange> {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm[:ss]");

    public MetadataDialog(Window owner, Archive archive, SizeStatisticsVisitor stats,
                          FormatCapabilities capabilities, List<String> selection) {
        ButtonType ok = DialogSupport.setUp(this, owner, "Властивості архіву", archive.getName(), "Зберегти");

        GridPane grid = DialogSupport.grid();
        int row = 0;
        grid.addRow(row++, DialogSupport.label("Шлях:"), selectable(archive.getPath().toString()));
        grid.addRow(row++, DialogSupport.label("Формат:"), new Label(archive.getFormat().displayName()
                + (archive.isMultiVolume() ? " (розбито на частини)" : "")));
        grid.addRow(row++, DialogSupport.label("Вміст:"), new Label("файлів: " + stats.getFileCount()
                + ", папок: " + stats.getFolderCount()));
        grid.addRow(row++, DialogSupport.label("Розмір:"), new Label(Formats.size(stats.getTotalSize())
                + " → " + Formats.size(archive.getSize()) + " (стиснення "
                + Formats.ratio(stats.getTotalSize(), stats.getTotalCompressedSize()) + ")"));
        grid.addRow(row++, DialogSupport.label("Змінено:"), new Label(Formats.dateTime(archive.getModifiedAt())));
        grid.add(new Separator(), 0, row++, 2, 1);

        String originalComment = Objects.requireNonNullElse(archive.getComment(), "");
        TextArea comment = new TextArea(originalComment);
        comment.setPrefRowCount(4);
        comment.setWrapText(true);
        comment.setDisable(!capabilities.editComment());
        if (!capabilities.editComment()) {
            comment.setPromptText("Формат не підтримує коментарі");
        }
        grid.addRow(row++, DialogSupport.label("Коментар:"), comment);

        String scope = selection.isEmpty() ? "усіх записів" : "вибраних записів (" + selection.size() + ")";
        CheckBox changeDate = new CheckBox("Змінити дату " + scope);
        DatePicker date = new DatePicker(LocalDate.now());
        TextField time = new TextField(LocalTime.now().withSecond(0).withNano(0).toString());
        time.setPrefColumnCount(6);
        HBox dateRow = new HBox(6, date, time);
        dateRow.disableProperty().bind(changeDate.selectedProperty().not());

        CheckBox changeAttributes = new CheckBox("Змінити права " + scope);
        TextField attributes = new TextField("rw-r--r--");
        attributes.setPromptText("rwxr-xr-x");
        attributes.setPrefColumnCount(10);
        attributes.disableProperty().bind(changeAttributes.selectedProperty().not());

        boolean entriesEditable = capabilities.editDates();
        changeDate.setDisable(!entriesEditable);
        changeAttributes.setDisable(!entriesEditable);
        grid.add(changeDate, 0, row++, 2, 1);
        grid.addRow(row++, DialogSupport.label("Дата й час:"), dateRow);
        grid.add(changeAttributes, 0, row++, 2, 1);
        grid.addRow(row++, DialogSupport.label("Права:"), attributes);
        if (!entriesEditable) {
            grid.add(new Label("Для цього формату дату й права записів змінити не можна."), 0, row, 2, 1);
        }
        getDialogPane().setContent(grid);
        getDialogPane().setPrefWidth(560);

        getDialogPane().lookupButton(ok).disableProperty().bind(Bindings.createBooleanBinding(() -> {
            boolean commentChanged = !comment.isDisabled() && !comment.getText().equals(originalComment);
            boolean dateOk = !changeDate.isSelected() || (date.getValue() != null && parseTime(time.getText()) != null);
            boolean attributesOk = !changeAttributes.isSelected()
                    || ArchiveEntry.isValidPosixAttributes(attributes.getText());
            boolean anything = commentChanged || changeDate.isSelected() || changeAttributes.isSelected();
            return !(anything && dateOk && attributesOk);
        }, comment.textProperty(), changeDate.selectedProperty(), date.valueProperty(), time.textProperty(),
                changeAttributes.selectedProperty(), attributes.textProperty()));

        setResultConverter(button -> {
            if (button != ok) {
                return null;
            }
            String newComment = comment.isDisabled() || comment.getText().equals(originalComment)
                    ? null : comment.getText();
            LocalDateTime modifiedAt = changeDate.isSelected()
                    ? LocalDateTime.of(date.getValue(), parseTime(time.getText())) : null;
            String attrs = changeAttributes.isSelected() ? attributes.getText() : null;
            return new MetadataChange(newComment, selection, modifiedAt, attrs);
        });
    }

    public Optional<MetadataChange> ask() {
        return showAndWait();
    }

    private static TextField selectable(String text) {
        TextField field = new TextField(text);
        field.setEditable(false);
        return field;
    }

    private static LocalTime parseTime(String text) {
        try {
            return LocalTime.parse(text.strip(), TIME);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
