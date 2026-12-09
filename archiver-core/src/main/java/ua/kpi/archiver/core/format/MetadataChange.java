package ua.kpi.archiver.core.format;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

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
