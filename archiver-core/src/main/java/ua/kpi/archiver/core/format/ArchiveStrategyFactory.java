package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.model.ArchiveFormat;

/** Фабрика стратегії (патерн Factory Method), для кожного формату своя. */
public abstract class ArchiveStrategyFactory {

    public abstract ArchiveFormat format();

    public abstract ArchiveStrategy createStrategy();
}
