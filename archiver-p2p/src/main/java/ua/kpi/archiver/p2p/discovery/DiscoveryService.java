package ua.kpi.archiver.p2p.discovery;

import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.p2p.protocol.Protocol;
import ua.kpi.archiver.p2p.protocol.Protocol.Announcement;
import ua.kpi.archiver.p2p.protocol.Protocol.Hello;

import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Автовиявлення вузлів у локальній мережі (ФВ-13): кожні 5 с надсилає UDP broadcast з
 * ідентифікатором, ім'ям і TCP-портом вузла та слухає оголошення інших. Вузол, від якого
 * не було оголошень понад 30 с, вважається offline. Центрального сервера немає.
 */
public class DiscoveryService implements Closeable {

    public static final Duration DEFAULT_INTERVAL = Duration.ofSeconds(5);
    public static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    private static final Logger LOG = Logger.getLogger(DiscoveryService.class.getName());

    /** Отримує повний список відомих вузлів щоразу, коли він змінюється. */
    @FunctionalInterface
    public interface Listener {
        void peersChanged(List<Peer> peers);
    }

    private final Hello self;
    private final int listenPort;
    private final Supplier<List<InetSocketAddress>> targets;
    private final Duration interval;
    private final Duration timeout;
    private final Listener listener;
    private final Map<UUID, Peer> peers = new ConcurrentHashMap<>();
    /** Коли востаннє було чути вузол саме з тієї адреси, що записана в {@link #peers}. */
    private final Map<UUID, LocalDateTime> addressSeen = new ConcurrentHashMap<>();
    private DatagramSocket socket;
    private Thread receiver;
    private Thread announcer;
    private volatile boolean running;

    /**
     * @param self       що оголошувати про себе
     * @param listenPort UDP-порт для прийому оголошень (0 — будь-який вільний)
     * @param targets    куди надсилати оголошення (broadcast-адреси мережі)
     */
    public DiscoveryService(Hello self, int listenPort, Supplier<List<InetSocketAddress>> targets,
                            Duration interval, Duration timeout, Listener listener) {
        this.self = self;
        this.listenPort = listenPort;
        this.targets = targets;
        this.interval = interval;
        this.timeout = timeout;
        this.listener = listener;
    }

    /** Служба для локальної мережі: оголошення на broadcast-адреси всіх інтерфейсів. */
    public static DiscoveryService forLan(Hello self, int udpPort, Listener listener) {
        return new DiscoveryService(self, udpPort, () -> broadcastTargets(udpPort),
                DEFAULT_INTERVAL, DEFAULT_TIMEOUT, listener);
    }

    public synchronized void start() throws SocketException {
        if (running) {
            return;
        }
        DatagramSocket s = new DatagramSocket(null);
        s.setReuseAddress(true);
        s.setBroadcast(true);
        s.bind(new InetSocketAddress(listenPort));
        socket = s;
        running = true;
        receiver = Thread.ofVirtual().name("p2p-discovery-receive").start(this::receiveLoop);
        announcer = Thread.ofVirtual().name("p2p-discovery-announce").start(this::announceLoop);
    }

    public int getPort() {
        return socket.getLocalPort();
    }

    /** Відомі вузли: спершу online, далі за ім'ям. */
    public List<Peer> peers() {
        List<Peer> list = new ArrayList<>(peers.values());
        list.sort(Comparator.comparing((Peer p) -> !p.online())
                .thenComparing(Peer::name, String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    /** Надсилає оголошення негайно (наприклад, після зміни імені чи порту). */
    public void announce() {
        send(Protocol.hello(self));
    }

    private void announceLoop() {
        while (running) {
            announce();
            expire(LocalDateTime.now());
            try {
                Thread.sleep(interval);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void receiveLoop() {
        byte[] buffer = new byte[Protocol.MAX_LINE];
        while (running) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (IOException e) {
                if (running) {
                    LOG.log(Level.FINE, "Помилка прийому UDP", e);
                }
                continue;
            }
            Announcement announcement = Protocol.parseAnnouncement(packet.getData(), packet.getLength());
            if (announcement != null) {
                handle(announcement, packet.getAddress(), LocalDateTime.now());
            }
        }
    }

    /** Обробляє оголошення; власні оголошення ігноруються. */
    void handle(Announcement a, InetAddress from, LocalDateTime now) {
        if (a.peerId().equals(self.peerId())) {
            return;
        }
        Peer old = peers.get(a.peerId());
        Peer updated;
        if (a.bye()) {
            if (old == null || !old.online()) {
                return;
            }
            updated = new Peer(old.peerId(), old.name(), old.ipAddress(), old.port(), old.lastSeen(), false);
        } else {
            // Вузол з кількома мережевими адаптерами чути з різних адрес: поточна лишається, поки вона жива.
            String address = from.getHostAddress();
            if (old != null && old.online() && !old.ipAddress().equals(address)
                    && addressSeen.get(a.peerId()).plus(timeout).isAfter(now)) {
                address = old.ipAddress();
            } else {
                addressSeen.put(a.peerId(), now);
            }
            updated = new Peer(a.peerId(), a.name(), address, a.tcpPort(), now, true);
        }
        peers.put(a.peerId(), updated);
        boolean changed = old == null || old.online() != updated.online() || old.port() != updated.port()
                || !old.ipAddress().equals(updated.ipAddress()) || !old.name().equals(updated.name());
        if (changed) {
            notifyListener();
        }
    }

    /** Позначає offline вузли, від яких давно не було оголошень. */
    void expire(LocalDateTime now) {
        LocalDateTime threshold = now.minus(timeout);
        boolean changed = false;
        for (Peer p : peers.values()) {
            if (p.online() && p.lastSeen().isBefore(threshold)) {
                peers.put(p.peerId(), new Peer(p.peerId(), p.name(), p.ipAddress(), p.port(), p.lastSeen(), false));
                changed = true;
            }
        }
        if (changed) {
            notifyListener();
        }
    }

    private void notifyListener() {
        try {
            listener.peersChanged(peers());
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Помилка обробника зміни вузлів", e);
        }
    }

    private void send(byte[] data) {
        DatagramSocket s = socket;
        if (s == null || s.isClosed()) {
            return;
        }
        for (InetSocketAddress target : targets.get()) {
            try {
                s.send(new DatagramPacket(data, data.length, target));
            } catch (IOException e) {
                LOG.log(Level.FINE, "Не вдалося надіслати оголошення на " + target, e);
            }
        }
    }

    /** Broadcast-адреси активних інтерфейсів і загальна 255.255.255.255. */
    public static List<InetSocketAddress> broadcastTargets(int port) {
        Set<InetAddress> addresses = new LinkedHashSet<>();
        try {
            for (NetworkInterface ni : NetworkInterface.networkInterfaces().toList()) {
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress address : ni.getInterfaceAddresses()) {
                    if (address.getBroadcast() != null) {
                        addresses.add(address.getBroadcast());
                    }
                }
            }
        } catch (SocketException e) {
            LOG.log(Level.FINE, "Не вдалося перелічити мережеві інтерфейси", e);
        }
        try {
            addresses.add(InetAddress.getByName("255.255.255.255"));
        } catch (IOException ignored) {
            // Літеральна адреса завжди розбирається.
        }
        return addresses.stream().map(a -> new InetSocketAddress(a, port)).toList();
    }

    @Override
    public synchronized void close() {
        if (!running) {
            return;
        }
        send(Protocol.bye(self.peerId()));
        running = false;
        announcer.interrupt();
        socket.close();
    }
}
