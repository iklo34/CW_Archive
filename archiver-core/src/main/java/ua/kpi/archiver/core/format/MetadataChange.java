package ua.kpi.archiver.core.format;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * Зміна метаданих архіву.
 *
 * @param comment    новий коментар; {@code null} — не змінювати, порожній рядок — видалити
 * @param entries    записи, яким змінюються дата й атрибути; порожня колекція — усі записи
 * @param modifiedAt нова дата зміни записів або {@code null}
 * @param attributes нові права {@code rwxr-xr-x} або {@code null}
 */
public record MetadataChange(String comment, Collection<String> entries, LocalDateTime modifiedAt, String attributes) {

    public MetadataChange {
        entries = List.copyOf(entries);
    }

    public static MetadataChange comment(String comment) {
        return new MetadataChange(comment, List.of(), null, null);
    }

    public boolean changesEntries() {
        return modifiedAt != null || attributes != null;
    }
}
