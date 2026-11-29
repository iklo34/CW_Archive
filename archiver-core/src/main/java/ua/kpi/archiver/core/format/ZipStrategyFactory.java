package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.model.ArchiveFormat;

public class ZipStrategyFactory extends ArchiveStrategyFactory {

    @Override
    public ArchiveFormat format() {
        return ArchiveFormat.ZIP;
    }

    @Override
    public ArchiveStrategy createStrategy() {
        return new ZipStrategy();
    }
}
