package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.ArchiveEngine;
import ua.kpi.archiver.core.adapter.CommonsCompressTarGzAdapter;
import ua.kpi.archiver.core.model.ArchiveFormat;

/** Стратегія формату .tar.gz: зміна архіву через перепакування, коментарів немає. */
public class TarGzStrategy extends EngineArchiveStrategy {

    private static final FormatCapabilities CAPABILITIES =
            new FormatCapabilities(true, true, true, true, false, true, true);

    public TarGzStrategy() {
        this(new CommonsCompressTarGzAdapter());
    }

    public TarGzStrategy(ArchiveEngine engine) {
        super(ArchiveFormat.TAR_GZ, engine);
    }

    @Override
    public FormatCapabilities capabilities() {
        return CAPABILITIES;
    }
}
