package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.UnaceCliAdapter;
import ua.kpi.archiver.core.model.ArchiveFormat;

/**
 * Стратегія формату ACE. Без консольного ACE 2.x формат доступний лише для читання,
 * а без {@code unace} — недоступний зовсім. Зміна, метадані й розбиття не підтримуються.
 */
public class AceStrategy extends EngineArchiveStrategy {

    private final UnaceCliAdapter adapter;

    public AceStrategy(UnaceCliAdapter adapter) {
        super(ArchiveFormat.ACE, adapter);
        this.adapter = adapter;
    }

    @Override
    public FormatCapabilities capabilities() {
        if (!adapter.canRead()) {
            return FormatCapabilities.unavailable();
        }
        return adapter.canCreate()
                ? new FormatCapabilities(true, false, true, true, false, false, false)
                : FormatCapabilities.readOnly();
    }
}
