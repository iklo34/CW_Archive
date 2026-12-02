package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.security.PasswordVault;

public class ZipStrategyFactory extends ArchiveStrategyFactory {

    private final PasswordVault passwords;

    public ZipStrategyFactory(PasswordVault passwords) {
        this.passwords = passwords;
    }

    @Override
    public ArchiveFormat format() {
        return ArchiveFormat.ZIP;
    }

    @Override
    public ArchiveStrategy createStrategy() {
        return new ZipStrategy(passwords);
    }
}
