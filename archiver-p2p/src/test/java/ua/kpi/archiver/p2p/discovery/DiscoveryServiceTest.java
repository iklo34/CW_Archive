package ua.kpi.archiver.p2p.discovery;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.p2p.protocol.Protocol.Announcement;
import ua.kpi.archiver.p2p.protocol.Protocol.Hello;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscoveryServiceTest {

    private static final Duration INTERVAL = Duration.ofMillis(100);
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    @Test
    void peersFindEachOtherAndByeMarksOffline() throws Exception {
        AtomicReference<InetSocketAddress> toB = new AtomicReference<>();
        AtomicReference<InetSocketAddress> toA = new AtomicReference<>();
        Hello a = new Hello(UUID.randomUUID(), 1111, "Вузол А");
        Hello b = new Hello(UUID.randomUUID(), 2222, "Вузол Б");
        try (DiscoveryService serviceA = new DiscoveryService(a, 0, () -> targets(toB), INTERVAL, TIMEOUT, p -> { });
             DiscoveryService serviceB = new DiscoveryService(b, 0, () -> targets(toA), INTERVAL, TIMEOUT, p -> { })) {
            serviceA.start();
            serviceB.start();
            InetAddress loopback = InetAddress.getLoopbackAddress();
            toA.set(new InetSocketAddress(loopback, serviceA.getPort()));
            toB.set(new InetSocketAddress(loopback, serviceB.getPort()));

            waitUntil(() -> serviceA.peers().size() == 1 && serviceB.peers().size() == 1);
            Peer seenByA = serviceA.peers().getFirst();
            assertEquals(b.peerId(), seenByA.peerId());
            assertEquals("Вузол Б", seenByA.name());
            assertEquals(2222, seenByA.port());
            assertTrue(seenByA.online());

            serviceB.close();
            waitUntil(() -> !serviceA.peers().getFirst().online());
        }
    }

    @Test
    void ownAnnouncementsAreIgnoredAndSilentPeersExpire() {
        Hello self = new Hello(UUID.randomUUID(), 1, "Я");
        AtomicInteger notifications = new AtomicInteger();
        DiscoveryService service = new DiscoveryService(self, 0, List::of, INTERVAL, TIMEOUT,
                p -> notifications.incrementAndGet());
        InetAddress from = InetAddress.getLoopbackAddress();
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 12, 0);

        service.handle(new Announcement(self.peerId(), false, 1, "Я"), from, now);
        assertTrue(service.peers().isEmpty());

        UUID other = UUID.randomUUID();
        service.handle(new Announcement(other, false, 45455, "Інший"), from, now);
        service.handle(new Announcement(other, false, 45455, "Інший"), from, now.plusSeconds(5));
        assertEquals(1, notifications.get(), "повторне оголошення без змін не сповіщає");

        service.expire(now.plusSeconds(20));
        assertTrue(service.peers().getFirst().online());
        service.expire(now.plusSeconds(40));
        assertFalse(service.peers().getFirst().online());
        assertEquals(2, notifications.get());

        service.handle(new Announcement(other, false, 45455, "Інший"), from, now.plusSeconds(45));
        assertTrue(service.peers().getFirst().online());
    }

    @Test
    void addressOfMultiHomedPeerIsStable() throws Exception {
        AtomicInteger notifications = new AtomicInteger();
        DiscoveryService service = new DiscoveryService(new Hello(UUID.randomUUID(), 1, "Я"), 0, List::of,
                INTERVAL, TIMEOUT, p -> notifications.incrementAndGet());
        Announcement hello = new Announcement(UUID.randomUUID(), false, 45455, "Інший");
        InetAddress lan = InetAddress.getByName("192.168.0.5");
        InetAddress vpn = InetAddress.getByName("10.0.0.5");
        LocalDateTime now = LocalDateTime.of(2026, 12, 1, 12, 0);

        for (int i = 0; i < 3; i++) {
            service.handle(hello, lan, now.plusSeconds(5 * i));
            service.handle(hello, vpn, now.plusSeconds(5 * i));
        }
        assertEquals("192.168.0.5", service.peers().getFirst().ipAddress());
        assertEquals(1, notifications.get());

        service.handle(hello, vpn, now.plusSeconds(11).plus(TIMEOUT));
        assertEquals("10.0.0.5", service.peers().getFirst().ipAddress(), "стара адреса замовкла");
    }

    private static List<InetSocketAddress> targets(AtomicReference<InetSocketAddress> target) {
        InetSocketAddress address = target.get();
        return address == null ? List.of() : List.of(address);
    }

    static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("Умова не виконалась за 10 с");
            }
            Thread.sleep(20);
        }
    }
}
