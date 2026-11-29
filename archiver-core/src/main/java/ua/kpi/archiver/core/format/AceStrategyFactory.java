package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.ProcessRunner;
import ua.kpi.archiver.core.adapter.ToolPaths;
import ua.kpi.archiver.core.adapter.UnaceCliAdapter;
import ua.kpi.archiver.core.model.ArchiveFormat;

/** Створює стратегію ACE з утилітами unace / ACE 2.x. */
public class AceStrategyFactory extends ArchiveStrategyFactory {

    private final ToolPaths tools;

    public AceStrategyFactory(ToolPaths tools) {
        this.tools = tools;
    }

    @Override
    public ArchiveFormat format() {
        return ArchiveFormat.ACE;
    }

    @Override
    public ArchiveStrategy createStrategy() {
        return new AceStrategy(new UnaceCliAdapter(tools.unace(), tools.ace(), new ProcessRunner()));
    }
}
