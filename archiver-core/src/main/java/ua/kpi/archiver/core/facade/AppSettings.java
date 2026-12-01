package ua.kpi.archiver.core.facade;

import ua.kpi.archiver.core.adapter.CreateOptions;
import ua.kpi.archiver.core.adapter.ToolPaths;
import ua.kpi.archiver.core.repository.SettingsRepository;

import java.nio.file.Path;
import java.util.Optional;
import java.util.UUID;

/** Типізовані налаштування програми (ФВ-17), що зберігаються в таблиці {@code settings}. */
public class AppSettings {

    public static final int DEFAULT_UDP_PORT = 45454;
    public static final int DEFAULT_TCP_PORT = 45455;

    private static final String DEFAULT_FOLDER = "folder.default";
    private static final String COMPRESSION_LEVEL = "compression.level";
    private static final String UDP_PORT = "p2p.udpPort";
    private static final String TCP_PORT = "p2p.tcpPort";
    private static final String PEER_ID = "p2p.peerId";
    private static final String PEER_NAME = "p2p.peerName";
    private static final String DOWNLOAD_FOLDER = "p2p.downloadFolder";
    private static final String RAR = "tools.rar";
    private static final String UNRAR = "tools.unrar";
    private static final String UNACE = "tools.unace";
    private static final String ACE = "tools.ace";

    private final SettingsRepository repository;

    public AppSettings(SettingsRepository repository) {
        this.repository = repository;
    }

    public Path getDefaultFolder() {
        return path(DEFAULT_FOLDER).orElse(Path.of(System.getProperty("user.home")));
    }

    public void setDefaultFolder(Path folder) {
        put(DEFAULT_FOLDER, folder);
    }

    public int getCompressionLevel() {
        return integer(COMPRESSION_LEVEL, CreateOptions.DEFAULT_LEVEL);
    }

    public void setCompressionLevel(int level) {
        if (level < 0 || level > 9) {
            throw new IllegalArgumentException("Рівень стиснення має бути від 0 до 9");
        }
        repository.put(COMPRESSION_LEVEL, Integer.toString(level));
    }

    public int getUdpPort() {
        return integer(UDP_PORT, DEFAULT_UDP_PORT);
    }

    public void setUdpPort(int port) {
        repository.put(UDP_PORT, Integer.toString(checkPort(port)));
    }

    public int getTcpPort() {
        return integer(TCP_PORT, DEFAULT_TCP_PORT);
    }

    public void setTcpPort(int port) {
        repository.put(TCP_PORT, Integer.toString(checkPort(port)));
    }

    /** Постійний ідентифікатор цього вузла; створюється під час першого звернення. */
    public UUID getPeerId() {
        return repository.get(PEER_ID).map(UUID::fromString).orElseGet(() -> {
            UUID id = UUID.randomUUID();
            repository.put(PEER_ID, id.toString());
            return id;
        });
    }

    public String getPeerName() {
        return repository.get(PEER_NAME).orElseGet(() -> {
            String host = System.getenv("COMPUTERNAME");
            return host != null ? host : System.getProperty("user.name", "Вузол");
        });
    }

    public void setPeerName(String name) {
        repository.put(PEER_NAME, name == null || name.isBlank() ? null : name.strip());
    }

    public Path getDownloadFolder() {
        return path(DOWNLOAD_FOLDER).orElse(Path.of(System.getProperty("user.home"), "Downloads"));
    }

    public void setDownloadFolder(Path folder) {
        put(DOWNLOAD_FOLDER, folder);
    }

    /** Шляхи до утиліт, задані користувачем; незадані — {@code null}. */
    public ToolPaths getToolPaths() {
        return new ToolPaths(path(RAR).orElse(null), path(UNRAR).orElse(null),
                path(UNACE).orElse(null), path(ACE).orElse(null));
    }

    public void setToolPaths(ToolPaths tools) {
        put(RAR, tools.rar());
        put(UNRAR, tools.unrar());
        put(UNACE, tools.unace());
        put(ACE, tools.ace());
    }

    private Optional<Path> path(String key) {
        return repository.get(key).filter(s -> !s.isBlank()).map(Path::of);
    }

    private void put(String key, Path value) {
        repository.put(key, value == null ? null : value.toString());
    }

    private int integer(String key, int defaultValue) {
        return repository.get(key).map(Integer::parseInt).orElse(defaultValue);
    }

    private static int checkPort(int port) {
        if (port < 1024 || port > 65535) {
            throw new IllegalArgumentException("Порт має бути в діапазоні 1024–65535");
        }
        return port;
    }
}
