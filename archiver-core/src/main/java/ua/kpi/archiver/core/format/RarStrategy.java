package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.RarCliAdapter;
import ua.kpi.archiver.core.model.ArchiveFormat;

/**
 * Стратегія формату RAR. Можливості залежать від утиліт: з {@code rar} доступні всі операції,
 * лише з {@code unrar} — перегляд, розпакування й тестування.
 */
public class RarStrategy extends EngineArchiveStrategy {

    private final RarCliAdapter adapter;

    public RarStrategy() {
        this(RarCliAdapter.detect());
    }

    public RarStrategy(RarCliAdapter adapter) {
        super(ArchiveFormat.RAR, adapter);
        this.adapter = adapter;
    }

    @Override
    public FormatCapabilities capabilities() {
        if (adapter.canWrite()) {
            return new FormatCapabilities(true, true, true, true, true, false, true);
        }
        return adapter.canRead() ? FormatCapabilities.readOnly() : FormatCapabilities.unavailable();
    }
}
