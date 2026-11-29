package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.model.ArchiveFormat;

/**
 * Творець стратегії формату (Factory Method). Кожен формат має власну конкретну фабрику,
 * яка вирішує, як саме створити й налаштувати стратегію.
 */
public abstract class ArchiveStrategyFactory {

    /** Формат, для якого фабрика створює стратегії. */
    public abstract ArchiveFormat format();

    /** Фабричний метод. */
    public abstract ArchiveStrategy createStrategy();
}
