package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.engine.UnaceCliAdapter;
import ua.kpi.archiver.core.model.ArchiveFormat;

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
