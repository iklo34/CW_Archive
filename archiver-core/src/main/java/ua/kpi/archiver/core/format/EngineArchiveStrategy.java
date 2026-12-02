package ua.kpi.archiver.core.format;

import ua.kpi.archiver.core.adapter.ArchiveEngine;
import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.checksum.ChecksumStrategy;
import ua.kpi.archiver.core.checksum.Sha256Strategy;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.ArchiveVolume;
import ua.kpi.archiver.core.split.VolumeSplitter;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.model.TestStatus;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.security.PasswordRequiredException;
import ua.kpi.archiver.core.visitor.EntryVerifier;
import ua.kpi.archiver.core.visitor.MetadataEditVisitor;
import ua.kpi.archiver.core.visitor.SizeStatisticsVisitor;
import ua.kpi.archiver.core.visitor.TestVisitor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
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
        return archive;
    }

    @Override
    public Archive list(Path path) throws IOException {
        Archive archive = new Archive(path, format);
        BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
        archive.setCreatedAt(LocalDateTime.ofInstant(attrs.creationTime().toInstant(), ZoneId.systemDefault()));
        refresh(archive);
        return archive;
    }

    @Override
    public void add(Archive archive, List<Path> sources, String targetFolder,
                    ProgressListener listener, CancellationToken token) throws IOException {
        require(capabilities().modify(), "додавання");
        int level = archive.getCompressionLevel() > 0 ? archive.getCompressionLevel() : CreateOptions.DEFAULT_LEVEL;
        TempFileWriter.write(archive.getPath(), temp ->
                engine.add(archive.getPath(), temp, sources, targetFolder, level, listener, token));
        refresh(archive);
    }

    @Override
    public void delete(Archive archive, Collection<String> entries,
                       ProgressListener listener, CancellationToken token) throws IOException {
        require(capabilities().modify(), "видалення");
        TempFileWriter.write(archive.getPath(), temp ->
                engine.delete(archive.getPath(), temp, entries, listener, token));
        refresh(archive);
    }

    @Override
    public TestResult test(Archive archive, ProgressListener listener, CancellationToken token) throws IOException {
        require(capabilities().test(), "тестування");
        long archiveId = archive.getId() == null ? 0 : archive.getId();
        SizeStatisticsVisitor stats = new SizeStatisticsVisitor();
        archive.accept(stats);
        try (EntryVerifier verifier = engine.openVerifier(archive.getPath(), token)) {
            TestVisitor visitor = new TestVisitor(verifier, stats.getTotalSize(), listener, token);
            archive.accept(visitor);
            return visitor.toResult(archiveId);
        } catch (PasswordRequiredException e) {
            throw e;
        } catch (IOException e) {
            return new TestResult(null, archiveId, LocalDateTime.now(), TestStatus.ERROR, 0,
                    "Не вдалося протестувати архів: " + e.getMessage());
        }
    }

    @Override
    public void editMetadata(Archive archive, MetadataChange change, CancellationToken token) throws IOException {
        if (change.comment() != null) {
            require(capabilities().editComment(), "редагування коментаря");
        }
        if (change.changesEntries()) {
            require(capabilities().editDates(), "редагування дат і атрибутів");
            archive.accept(new MetadataEditVisitor(change.entries(), change.modifiedAt(), change.attributes()));
        }
        String comment = change.comment() != null ? change.comment() : archive.getComment();
        try {
            TempFileWriter.write(archive.getPath(), temp ->
                    engine.updateMetadata(archive.getPath(), temp, archive.getRoot(), comment, token));
        } finally {
            // Дерево вже змінене відвідувачем — після помилки воно має знову відповідати файлу.
            refresh(archive);
        }
    }

    @Override
    public List<ArchiveVolume> split(Archive archive, long partSize, Path destination,
                                     ProgressListener listener, CancellationToken token) throws IOException {
        require(capabilities().split(), "розбиття на частини");
        VolumeSplitter.checkNoVolumes(archive.getPath(), destination);
        List<Path> parts = engine.split(archive.getPath(), destination, partSize, listener, token);
        long archiveId = archive.getId() == null ? 0 : archive.getId();
        ChecksumStrategy sha256 = new Sha256Strategy();
        List<ArchiveVolume> volumes = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            Path part = parts.get(i);
            volumes.add(new ArchiveVolume(null, archiveId, i + 1, part, Files.size(part), sha256.compute(part)));
        }
        return volumes;
    }

    @Override
    public void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token)
            throws IOException {
        if (VolumeSplitter.isRawPart(anyVolume)) {
            TempFileWriter.write(output, temp -> VolumeSplitter.mergeRaw(anyVolume, temp, listener, token));
        } else {
            TempFileWriter.write(output, temp -> engine.merge(anyVolume, temp, listener, token));
        }
    }

    /** Перечитує розмір, дату зміни, коментар і дерево записів з файлу архіву. */
    protected void refresh(Archive archive) throws IOException {
        Path path = archive.getPath();
        BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
        archive.setSize(attrs.size());
        archive.setModifiedAt(LocalDateTime.ofInstant(attrs.lastModifiedTime().toInstant(), ZoneId.systemDefault()));
        archive.setComment(engine.readComment(path));
        archive.setRoot(engine.list(path));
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
