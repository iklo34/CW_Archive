package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.ProcessRunner;
import ua.kpi.archiver.core.adapter.RarCliAdapter;
import ua.kpi.archiver.core.adapter.ToolPaths;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.security.PasswordVault;

/** Створює стратегію RAR з утилітами, шляхи до яких задано в налаштуваннях або знайдено автоматично. */
public class RarStrategyFactory extends ArchiveStrategyFactory {

    private final ToolPaths tools;
    private final PasswordVault passwords;

    public RarStrategyFactory(ToolPaths tools, PasswordVault passwords) {
        this.tools = tools;
        this.passwords = passwords;
    }

    @Override
    public ArchiveFormat format() {
        return ArchiveFormat.RAR;
    }

    @Override
    public ArchiveStrategy createStrategy() {
        return new RarStrategy(new RarCliAdapter(tools.rar(), tools.unrar(), new ProcessRunner(), passwords));
    }
}
