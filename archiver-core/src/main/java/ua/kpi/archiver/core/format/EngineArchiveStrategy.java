package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.ArchiveEngine;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;

/** Спільна частина стратегій: делегування адаптеру {@link ArchiveEngine}, тимчасові файли, перевірка можливостей. */
public abstract class EngineArchiveStrategy implements ArchiveStrategy {

    protected final ArchiveEngine engine;
    private final ArchiveFormat format;

    protected EngineArchiveStrategy(ArchiveFormat format, ArchiveEngine engine) {
        this.format = format;
        this.engine = engine;
    }

    @Override
    public ArchiveFormat format() {
        return format;
    }

    @Override
    public Archive create(Path target, List<Path> sources, CreateOptions options,
                          ProgressListener listener, CancellationToken token) throws IOException {
        require(capabilities().create(), "створення");
        TempFileWriter.write(target, temp -> engine.create(temp, sources, options, listener, token));
        Archive archive = list(target);
        archive.setCompressionLevel(options.compressionLevel());
        archive.setComment(options.comment());
        return archive;
    }

    @Override
    public Archive list(Path path) throws IOException {
        Archive archive = new Archive(path, format);
        BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
        archive.setSize(attrs.size());
        archive.setCreatedAt(LocalDateTime.ofInstant(attrs.creationTime().toInstant(), ZoneId.systemDefault()));
        archive.setModifiedAt(LocalDateTime.ofInstant(attrs.lastModifiedTime().toInstant(), ZoneId.systemDefault()));
        archive.setRoot(engine.list(path));
        return archive;
    }

    @Override
    public void extract(Archive archive, Collection<String> entries, Path destination,
                        ProgressListener listener, CancellationToken token) throws IOException {
        require(capabilities().extract(), "розпакування");
        engine.extract(archive.getPath(), entries, destination, listener, token);
    }

    /** @throws UnsupportedOperationException якщо формат не підтримує операцію */
    protected void require(boolean supported, String operation) {
        if (!supported) {
            throw new UnsupportedOperationException(
                    "Формат " + format.displayName() + " не підтримує операцію: " + operation);
        }
    }
}
