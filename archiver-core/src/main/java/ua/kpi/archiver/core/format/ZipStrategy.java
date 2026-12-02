package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.ArchiveEngine;
import ua.kpi.archiver.core.adapter.CommonsCompressZipAdapter;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.security.PasswordVault;

/** Стратегія формату ZIP. */
public class ZipStrategy extends EngineArchiveStrategy {

    private static final FormatCapabilities CAPABILITIES =
            new FormatCapabilities(true, true, true, true, true, true, true);

    public ZipStrategy() {
        this(new PasswordVault());
    }

    public ZipStrategy(PasswordVault passwords) {
        this(new CommonsCompressZipAdapter(passwords));
    }

    public ZipStrategy(ArchiveEngine engine) {
        super(ArchiveFormat.ZIP, engine);
    }

    @Override
    public FormatCapabilities capabilities() {
        return CAPABILITIES;
    }
}
