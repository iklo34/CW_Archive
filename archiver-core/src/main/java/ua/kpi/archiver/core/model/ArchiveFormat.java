package ua.kpi.archiver.core.model;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Підтримувані формати архівів. */
public enum ArchiveFormat {
    ZIP("ZIP", List.of(".zip")),
    TAR_GZ("TAR.GZ", List.of(".tar.gz", ".tgz")),
    RAR("RAR", List.of(".rar")),
    ACE("ACE", List.of(".ace"));

    private final String displayName;
    private final List<String> extensions;

    ArchiveFormat(String displayName, List<String> extensions) {
        this.displayName = displayName;
        this.extensions = extensions;
    }

    public String displayName() {
        return displayName;
    }

    /** Усі розширення формату; перше є основним і використовується під час створення. */
    public List<String> extensions() {
        return extensions;
    }

    public String defaultExtension() {
        return extensions.getFirst();
    }

    /** Визначає формат за іменем файлу (без урахування регістру). */
    public static Optional<ArchiveFormat> fromFileName(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        for (ArchiveFormat format : values()) {
            for (String ext : format.extensions) {
                if (lower.endsWith(ext)) {
                    return Optional.of(format);
                }
            }
        }
        return Optional.empty();
    }
}
