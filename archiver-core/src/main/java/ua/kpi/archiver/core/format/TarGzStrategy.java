package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.engine.ArchiveEngine;
import ua.kpi.archiver.core.engine.CommonsCompressTarGzAdapter;
import ua.kpi.archiver.core.model.ArchiveFormat;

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
