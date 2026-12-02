package ua.kpi.archiver.core.facade;

import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.adapter.ToolPaths;
import ua.kpi.archiver.core.checksum.ChecksumStrategy;
import ua.kpi.archiver.core.format.ArchiveStrategy;
import ua.kpi.archiver.core.format.ArchiveStrategyProvider;
import ua.kpi.archiver.core.format.FormatCapabilities;
import ua.kpi.archiver.core.format.MetadataChange;
import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;
import ua.kpi.archiver.core.model.ArchiveVolume;
import ua.kpi.archiver.core.model.ChecksumAlgorithm;
import ua.kpi.archiver.core.model.ChecksumRecord;
import ua.kpi.archiver.core.model.Direction;
import ua.kpi.archiver.core.model.OperationLog;
import ua.kpi.archiver.core.model.OperationStatus;
import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.core.model.TransferSession;
import ua.kpi.archiver.core.model.OperationType;
import ua.kpi.archiver.core.model.SharedArchive;
import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.progress.ProgressTracker;
import ua.kpi.archiver.core.repository.ArchiveRepository;
import ua.kpi.archiver.core.repository.ArchiveVolumeRepository;
import ua.kpi.archiver.core.repository.ChecksumRecordRepository;
import ua.kpi.archiver.core.repository.Database;
import ua.kpi.archiver.core.repository.JdbcArchiveRepository;
import ua.kpi.archiver.core.repository.JdbcArchiveVolumeRepository;
import ua.kpi.archiver.core.repository.JdbcChecksumRecordRepository;
import ua.kpi.archiver.core.repository.JdbcOperationLogRepository;
import ua.kpi.archiver.core.repository.JdbcPeerRepository;
import ua.kpi.archiver.core.repository.JdbcTransferSessionRepository;
import ua.kpi.archiver.core.repository.PeerRepository;
import ua.kpi.archiver.core.repository.TransferSessionRepository;
import ua.kpi.archiver.core.repository.JdbcSettingsRepository;
import ua.kpi.archiver.core.repository.JdbcSharedArchiveRepository;
import ua.kpi.archiver.core.repository.JdbcTestResultRepository;
import ua.kpi.archiver.core.repository.OperationLogRepository;
import ua.kpi.archiver.core.repository.SharedArchiveRepository;
import ua.kpi.archiver.core.repository.TestResultRepository;
import ua.kpi.archiver.core.security.PasswordVault;
import ua.kpi.archiver.core.split.VolumeSplitter;
import ua.kpi.archiver.core.visitor.ChecksumVisitor;
import ua.kpi.archiver.core.visitor.SizeStatisticsVisitor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CancellationException;

/**
 * Єдина точка входу для UI (Facade). Приховує вибір стратегії формату, обчислення контрольних сум,
 * тестування, журнал операцій і роботу з базою даних. Методи синхронні: UI викликає їх у фонових задачах.
 */
public class ArchiveManagerFacade {

    private static final int RECENT_LIMIT = 10;

    private final Database database;
    private final ArchiveRepository archives;
    private final ArchiveVolumeRepository volumes;
    private final ChecksumRecordRepository checksums;
    private final TestResultRepository testResults;
    private final OperationLogRepository logs;
    private final SharedArchiveRepository shared;
    private final PeerRepository peers;
    private final TransferSessionRepository transfers;
    private final AppSettings settings;
    private final OperationJournal journal;
    private final PasswordVault passwords = new PasswordVault();
    private volatile ArchiveStrategyProvider strategies;
    private volatile PeerTransport transport;

    public ArchiveManagerFacade(Database database) {
        this.database = database;
        this.archives = new JdbcArchiveRepository(database);
        this.volumes = new JdbcArchiveVolumeRepository(database);
        this.checksums = new JdbcChecksumRecordRepository(database);
        this.testResults = new JdbcTestResultRepository(database);
        this.logs = new JdbcOperationLogRepository(database);
        this.shared = new JdbcSharedArchiveRepository(database);
        this.peers = new JdbcPeerRepository(database);
        this.transfers = new JdbcTransferSessionRepository(database);
        this.settings = new AppSettings(new JdbcSettingsRepository(database));
        this.journal = new OperationJournal(logs);
        reloadTools();
    }

    /** Відкриває базу в стандартному місці й створює фасад. */
    public static ArchiveManagerFacade openDefault() {
        return new ArchiveManagerFacade(Database.open(Database.defaultLocation()));
    }

    public Database getDatabase() {
        return database;
    }

    public AppSettings getSettings() {
        return settings;
    }

    /** Перечитує шляхи до утиліт: задані в налаштуваннях мають пріоритет над знайденими автоматично. */
    public final void reloadTools() {
        ToolPaths tools = settings.getToolPaths().orElse(ToolPaths.detect());
        strategies = ArchiveStrategyProvider.withDefaults(tools, passwords);
    }

    public FormatCapabilities capabilities(ArchiveFormat format) {
        return strategies.forFormat(format).capabilities();
    }

    // ---- Створення й відкриття ----

    /**
     * Створює архів (ФВ-01), рахує його SHA-256, реєструє в історії та журналі.
     *
     * @return створений і відкритий архів
     */
    public Archive createArchive(Path target, ArchiveFormat format, List<Path> sources, CreateOptions options,
                                 ProgressListener listener, CancellationToken token) throws IOException {
        ArchiveStrategy strategy = strategies.forFormat(format);
        return journal.run(OperationType.CREATE, null, () -> {
            Archive archive = strategy.create(target, sources, options, listener, token);
            archive.setCreatedAt(LocalDateTime.now());
            register(archive);
            String sha = ChecksumStrategy.of(ChecksumAlgorithm.SHA256).compute(archive.getPath());
            checksums.save(new ChecksumRecord(null, archive.getId(), ChecksumAlgorithm.SHA256, sha,
                    LocalDateTime.now(), null));
            return archive;
        }, a -> "Створено " + a.getName() + " (" + format.displayName() + "), файлів: " + sources.size(),
                Archive::getId);
    }

    /** Відкриває архів (ФВ-02): читає дерево записів і додає архів у список нещодавніх. */
    public Archive open(Path path) throws IOException {
        ArchiveStrategy strategy = strategies.forFile(path);
        Long knownId = archives.findByPath(path).map(Archive::getId).orElse(null);
        return journal.run(OperationType.OPEN, knownId, () -> {
            Archive archive = strategy.list(path);
            archives.findByPath(path).ifPresent(saved -> {
                archive.setCompressionLevel(saved.getCompressionLevel());
                archive.setMultiVolume(saved.isMultiVolume());
            });
            register(archive);
            return archive;
        }, a -> "Записів верхнього рівня: " + a.getEntries().size(), Archive::getId);
    }

    /**
     * Запам'ятовує пароль архіву до закриття програми. Якщо операція завершилася
     * {@link ua.kpi.archiver.core.security.PasswordRequiredException}, після цього її слід повторити.
     */
    public void setPassword(Path archive, String password) {
        passwords.put(archive, password);
    }

    public Optional<Archive> findArchive(long id) {
        return archives.findById(id);
    }

    public List<Archive> recentArchives() {
        return archives.findRecent(RECENT_LIMIT);
    }

    // ---- Зміна вмісту ----

    public void addEntries(Archive archive, List<Path> sources, String targetFolder,
                           ProgressListener listener, CancellationToken token) throws IOException {
        journal.run(OperationType.ADD, archive.getId(), () -> {
            strategy(archive).add(archive, sources, targetFolder, listener, token);
            archives.save(archive);
            refreshShare(archive);
            return archive;
        }, a -> "Додано: " + names(sources) + (targetFolder.isBlank() ? "" : " у " + targetFolder));
    }

    public void deleteEntries(Archive archive, Collection<String> entries,
                              ProgressListener listener, CancellationToken token) throws IOException {
        journal.run(OperationType.DELETE, archive.getId(), () -> {
            strategy(archive).delete(archive, entries, listener, token);
            archives.save(archive);
            refreshShare(archive);
            return archive;
        }, a -> "Видалено: " + String.join(", ", entries));
    }

    /** Розпаковує весь архів (порожня колекція) або вибрані записи (ФВ-05). */
    public void extract(Archive archive, Collection<String> entries, Path destination,
                        ProgressListener listener, CancellationToken token) throws IOException {
        journal.run(OperationType.EXTRACT, archive.getId(), () -> {
            strategy(archive).extract(archive, entries, destination, listener, token);
            return destination;
        }, d -> (entries.isEmpty() ? "Увесь архів" : "Записів: " + entries.size()) + " → " + d);
    }

    public void editMetadata(Archive archive, MetadataChange change, CancellationToken token) throws IOException {
        journal.run(OperationType.EDIT_METADATA, archive.getId(), () -> {
            strategy(archive).editMetadata(archive, change, token);
            archives.save(archive);
            refreshShare(archive);
            return archive;
        }, a -> describe(change));
    }

    // ---- Перевірки ----

    /** Тестує архів (ФВ-08) і зберігає результат. */
    public TestResult test(Archive archive, ProgressListener listener, CancellationToken token) throws IOException {
        return journal.run(OperationType.TEST, archive.getId(), () -> {
            TestResult result = strategy(archive).test(archive, listener, token);
            return testResults.save(result);
        }, r -> r.status() + ": " + firstLine(r.message()));
    }

    /**
     * Обчислює контрольну суму файлу архіву (ФВ-07) і, якщо задано еталон, порівнює з ним.
     *
     * @param expected еталонне значення або {@code null}
     */
    public ChecksumRecord computeChecksum(Archive archive, ChecksumAlgorithm algorithm, String expected,
                                          ProgressListener listener, CancellationToken token) throws IOException {
        return journal.run(OperationType.CHECKSUM, archive.getId(), () -> {
            ChecksumStrategy strategy = ChecksumStrategy.of(algorithm);
            ProgressTracker tracker = new ProgressTracker(Files.size(archive.getPath()), listener, token);
            String value;
            try (InputStream in = tracker.counting(Files.newInputStream(archive.getPath()))) {
                value = strategy.compute(in);
            }
            Boolean valid = expected == null || expected.isBlank() ? null : strategy.matches(expected, value);
            return checksums.save(new ChecksumRecord(null, archive.getId(), algorithm, value, LocalDateTime.now(), valid));
        }, r -> algorithm.displayName() + " = " + r.value()
                + (r.valid() == null ? "" : r.valid() ? " (збігається з еталоном)" : " (НЕ збігається з еталоном)"));
    }

    public List<ChecksumRecord> checksumHistory(Archive archive) {
        return checksums.findByArchive(archive.getId());
    }

    /** Маніфест SFV зі збережених у архіві CRC-32 записів. */
    public String entryChecksumManifest(Archive archive) {
        ChecksumVisitor visitor = new ChecksumVisitor();
        archive.accept(visitor);
        return visitor.toSfv();
    }

    public SizeStatisticsVisitor statistics(Archive archive) {
        SizeStatisticsVisitor visitor = new SizeStatisticsVisitor();
        archive.accept(visitor);
        return visitor;
    }

    // ---- Томи ----

    /** Розбиває архів на частини (ФВ-09) і зберігає томи з їхніми SHA-256. */
    public List<ArchiveVolume> split(Archive archive, long partSize, Path destination,
                                     ProgressListener listener, CancellationToken token) throws IOException {
        return journal.run(OperationType.SPLIT, archive.getId(), () -> {
            List<ArchiveVolume> parts = strategy(archive).split(archive, partSize, destination, listener, token);
            archive.setMultiVolume(true);
            archives.save(archive);
            return volumes.replaceAll(archive.getId(), parts);
        }, parts -> "Частин: " + parts.size() + " у " + destination);
    }

    public List<ArchiveVolume> volumes(Archive archive) {
        return volumes.findByArchive(archive.getId());
    }

    /** Об'єднує частини в один архів і відкриває його. */
    public Archive merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token)
            throws IOException {
        ArchiveFormat format = VolumeSplitter.formatOf(anyVolume).orElseThrow(() ->
                new IllegalArgumentException("Невідомий формат томів: " + anyVolume.getFileName()));
        journal.run(OperationType.MERGE, null, () -> {
            strategies.forFormat(format).merge(anyVolume, output, listener, token);
            String password = passwords.get(anyVolume);
            if (password != null) {
                passwords.put(output, password);
            }
            return output;
        }, o -> anyVolume.getFileName() + " → " + o);
        return open(output);
    }

    // ---- Спільний доступ ----

    /** Архів разом із позначкою спільного доступу. */
    public record SharedEntry(Archive archive, SharedArchive shared) {
    }

    /** Надає архів у спільний доступ (ФВ-14); SHA-256 потрібен отримувачам для перевірки. */
    public SharedArchive share(Archive archive) throws IOException {
        return journal.run(OperationType.SHARE, archive.getId(), () -> {
            String sha = ChecksumStrategy.of(ChecksumAlgorithm.SHA256).compute(archive.getPath());
            return shared.share(archive.getId(), sha);
        }, s -> "Надано доступ, SHA-256 " + s.sha256());
    }

    public void unshare(Archive archive) throws IOException {
        journal.run(OperationType.SHARE, archive.getId(), () -> {
            shared.unshare(archive.getId());
            return archive;
        }, a -> "Доступ закрито");
    }

    /** Після зміни файлу спільного архіву оновлює його SHA-256, інакше отримувачі відкинуть завантаження. */
    private void refreshShare(Archive archive) throws IOException {
        if (isShared(archive)) {
            shared.share(archive.getId(), ChecksumStrategy.of(ChecksumAlgorithm.SHA256).compute(archive.getPath()));
        }
    }

    public boolean isShared(Archive archive) {
        return archive.getId() != null
                && shared.findByArchive(archive.getId()).map(SharedArchive::active).orElse(false);
    }

    /** Активні спільні архіви, файли яких ще існують. */
    public List<SharedEntry> sharedArchives() {
        List<SharedEntry> result = new ArrayList<>();
        for (SharedArchive s : shared.findActive()) {
            archives.findById(s.archiveId())
                    .filter(a -> Files.isRegularFile(a.getPath()))
                    .ifPresent(a -> result.add(new SharedEntry(a, s)));
        }
        return result;
    }

    public Optional<SharedEntry> findShared(long archiveId) {
        return sharedArchives().stream().filter(e -> e.archive().getId() == archiveId).findFirst();
    }

    // ---- P2P ----

    /** Підключає мережевий транспорт (його створює модуль p2p під час запуску вузла). */
    public void setTransport(PeerTransport transport) {
        this.transport = transport;
    }

    /** Запам'ятовує вузол, знайдений у мережі, або оновлює його стан. */
    public void savePeer(Peer peer) {
        peers.save(peer);
    }

    public List<Peer> knownPeers() {
        return peers.findAll();
    }

    /** Спільні архіви віддаленого вузла (ФВ-15). */
    public List<RemoteArchive> remoteArchives(Peer peer) throws IOException {
        return requireTransport().list(peer);
    }

    /**
     * Завантажує архів з іншого вузла в папку (ФВ-15, ФВ-16). Дані пишуться в тимчасовий
     * {@code .part}-файл, тож перерване завантаження наступного разу продовжується з місця обриву.
     * Після передачі звіряється SHA-256; якщо файл пошкоджено, він завантажується повторно один раз.
     *
     * @return завантажений і відкритий архів
     */
    public Archive download(Peer peer, RemoteArchive remote, Path folder,
                            ProgressListener listener, CancellationToken token) throws IOException {
        PeerTransport net = requireTransport();
        String name = safeFileName(remote.name());
        ArchiveFormat format = ArchiveFormat.fromFileName(name).orElseThrow(() ->
                new IOException("Непідтримуваний тип файлу: " + name));
        Files.createDirectories(folder);
        Path target = uniqueTarget(folder, name);
        String sha = remote.sha256().toLowerCase(Locale.ROOT);
        Path part = folder.resolve(".archiver-" + sha.substring(0, Math.min(16, sha.length())) + "-" + name + ".part");

        peers.save(peer);
        Archive record = new Archive(target, format);
        record.setSize(remote.size());
        record.setCreatedAt(LocalDateTime.now());
        archives.save(record);
        TransferSession session = transfers.save(new TransferSession(null, record.getId(), peer.peerId(),
                Direction.DOWNLOAD, LocalDateTime.now(), 0, OperationStatus.IN_PROGRESS));

        ChecksumStrategy sha256 = ChecksumStrategy.of(ChecksumAlgorithm.SHA256);
        try {
            journal.run(OperationType.DOWNLOAD, record.getId(), () -> {
                net.download(peer, remote, part, listener, token);
                if (!sha256.matches(sha, sha256.compute(part))) {
                    // Пошкоджені дані не докачуються, а завантажуються заново.
                    Files.deleteIfExists(part);
                    net.download(peer, remote, part, listener, token);
                    if (!sha256.matches(sha, sha256.compute(part))) {
                        Files.deleteIfExists(part);
                        throw new IOException("SHA-256 завантаженого файлу не збігається з очікуваною: "
                                + "файл пошкоджено під час передачі");
                    }
                }
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
                checksums.save(new ChecksumRecord(null, record.getId(), ChecksumAlgorithm.SHA256, sha,
                        LocalDateTime.now(), true));
                return target;
            }, t -> "З вузла " + peer.name() + ": " + name + " (" + remote.size() + " Б), SHA-256 збігається");
            transfers.save(session.withProgress(remote.size(), OperationStatus.SUCCESS));
        } catch (CancellationException e) {
            transfers.save(session.withProgress(sizeOf(part), OperationStatus.CANCELLED));
            throw e;
        } catch (IOException | RuntimeException e) {
            transfers.save(session.withProgress(sizeOf(part), OperationStatus.FAILED));
            throw e;
        }
        return open(target);
    }

    public List<TransferSession> transferHistory(int limit) {
        return transfers.findRecent(limit);
    }

    private PeerTransport requireTransport() {
        PeerTransport net = transport;
        if (net == null) {
            throw new IllegalStateException("Мережевий модуль не запущено");
        }
        return net;
    }

    /** Лише ім'я файлу без шляху й недопустимих символів: ім'я приходить з мережі. */
    static String safeFileName(String remoteName) {
        String name = remoteName == null ? "" : remoteName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1)
                .replaceAll("[:*?\"<>|\\p{Cntrl}]", "_")
                .strip();
        while (name.startsWith(".")) {
            name = name.substring(1);
        }
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Некоректне ім'я файлу від вузла: " + remoteName);
        }
        return name;
    }

    /** {@code a.zip}, якщо вільне, інакше {@code a (1).zip}, {@code a (2).zip}… */
    private static Path uniqueTarget(Path folder, String name) {
        Path target = folder.resolve(name);
        String extension = ArchiveFormat.fromFileName(name)
                .flatMap(f -> f.extensions().stream().filter(e -> name.toLowerCase(Locale.ROOT).endsWith(e)).findFirst())
                .orElse("");
        String base = name.substring(0, name.length() - extension.length());
        for (int i = 1; Files.exists(target); i++) {
            target = folder.resolve(base + " (" + i + ")" + extension);
        }
        return target;
    }

    private static long sizeOf(Path file) {
        try {
            return Files.exists(file) ? Files.size(file) : 0;
        } catch (IOException e) {
            return 0;
        }
    }

    // ---- Історія ----

    public List<OperationLog> history(int limit) {
        return logs.findRecent(limit);
    }

    public List<TestResult> testHistory(Archive archive) {
        return testResults.findByArchive(archive.getId());
    }

    // ---- Допоміжне ----

    private ArchiveStrategy strategy(Archive archive) {
        return strategies.forFormat(archive.getFormat());
    }

    private void register(Archive archive) {
        archives.save(archive);
        archives.markOpened(archive.getId(), LocalDateTime.now());
    }

    private static String names(List<Path> sources) {
        return String.join(", ", sources.stream().map(p -> p.getFileName().toString()).toList());
    }

    private static String firstLine(String text) {
        if (text == null) {
            return "";
        }
        int nl = text.indexOf('\n');
        return nl < 0 ? text : text.substring(0, nl);
    }

    private static String describe(MetadataChange change) {
        List<String> parts = new ArrayList<>();
        if (change.comment() != null) {
            parts.add(change.comment().isEmpty() ? "коментар видалено" : "коментар змінено");
        }
        if (change.modifiedAt() != null) {
            parts.add("дата: " + change.modifiedAt());
        }
        if (change.attributes() != null) {
            parts.add("атрибути: " + change.attributes());
        }
        return String.join(", ", parts);
    }
}
