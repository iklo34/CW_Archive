package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.model.ArchiveFormat;

public class TarGzStrategyFactory extends ArchiveStrategyFactory {

    @Override
    public ArchiveFormat format() {
        return ArchiveFormat.TAR_GZ;
    }

    @Override
    public ArchiveStrategy createStrategy() {
        return new TarGzStrategy();
    }
}
