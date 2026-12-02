package ua.kpi.archiver.p2p.protocol;

import org.junit.jupiter.api.Test;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.p2p.protocol.Protocol.Announcement;
import ua.kpi.archiver.p2p.protocol.Protocol.Hello;

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProtocolTest {

    @Test
    void helloRoundTripKeepsUnicodeNameAndStripsSeparators() {
        UUID id = UUID.randomUUID();
        byte[] data = Protocol.hello(new Hello(id, 45455, "ПК\tАндрія\n"));
        Announcement a = Protocol.parseAnnouncement(data, data.length);
        assertEquals(id, a.peerId());
        assertEquals(45455, a.tcpPort());
        assertEquals("ПК Андрія", a.name());
        assertEquals(false, a.bye());
    }

    @Test
    void byeIsRecognised() {
        UUID id = UUID.randomUUID();
        byte[] data = Protocol.bye(id);
        Announcement a = Protocol.parseAnnouncement(data, data.length);
        assertTrue(a.bye());
        assertEquals(id, a.peerId());
    }

    @Test
    void foreignOrBrokenPacketsAreIgnored() {
        for (String text : new String[]{"hello", "ARCHIVER/1 HELLO\tnot-a-uuid\t1\tx",
                "ARCHIVER/1 HELLO\t" + UUID.randomUUID() + "\t70000\tx", "OTHER/1 HELLO\t" + UUID.randomUUID() + "\t1\tx"}) {
            byte[] data = text.getBytes(StandardCharsets.UTF_8);
            assertNull(Protocol.parseAnnouncement(data, data.length), text);
        }
    }

    @Test
    void archiveLineRoundTrip() throws Exception {
        RemoteArchive archive = new RemoteArchive(7, "звіт 2026.zip", 1234, "a".repeat(64));
        assertEquals(archive, Protocol.parseArchiveLine(Protocol.archiveLine(archive)));
        assertThrows(ProtocolException.class, () -> Protocol.parseArchiveLine("1\tx\t-5\t" + "a".repeat(64)));
        assertThrows(ProtocolException.class, () -> Protocol.parseArchiveLine("1\tx\t5\tnot-a-hash"));
    }

    @Test
    void readLineStopsAtNewlineAndLimitsLength() throws Exception {
        ByteArrayInputStream in = new ByteArrayInputStream("DATA\t3\r\nabc".getBytes(StandardCharsets.UTF_8));
        assertEquals("DATA\t3", Protocol.readLine(in));
        assertEquals('a', in.read());

        assertThrows(EOFException.class, () -> Protocol.readLine(new ByteArrayInputStream("LIST".getBytes())));
        byte[] huge = new byte[Protocol.MAX_LINE + 10];
        java.util.Arrays.fill(huge, (byte) 'x');
        assertThrows(ProtocolException.class, () -> Protocol.readLine(new ByteArrayInputStream(huge)));
    }
}
