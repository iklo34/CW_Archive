package ua.kpi.archiver.p2p.protocol;

import ua.kpi.archiver.core.model.RemoteArchive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ProtocolException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Простий текстовий протокол P2P-архіватора. Рядки в UTF-8 закінчуються {@code \n}, поля
 * розділяються табуляцією.
 *
 * <pre>
 * UDP (оголошення кожні 5 с):  ARCHIVER/1 HELLO &lt;peerId&gt; &lt;tcpPort&gt; &lt;name&gt;
 *                              ARCHIVER/1 BYE &lt;peerId&gt;
 * TCP запит:                   LIST
 * TCP відповідь:               ARCHIVES &lt;n&gt;, далі n рядків &lt;id&gt; &lt;name&gt; &lt;size&gt; &lt;sha256&gt;
 * TCP запит:                   GET &lt;id&gt; &lt;offset&gt;
 * TCP відповідь:               DATA &lt;length&gt;, далі length байтів файлу, починаючи з offset
 * TCP помилка:                 ERROR &lt;повідомлення&gt;
 * </pre>
 */
public final class Protocol {

    public static final String MAGIC = "ARCHIVER/1";
    public static final String HELLO = "HELLO";
    public static final String BYE = "BYE";
    public static final String LIST = "LIST";
    public static final String ARCHIVES = "ARCHIVES";
    public static final String GET = "GET";
    public static final String DATA = "DATA";
    public static final String ERROR = "ERROR";

    /** Межа довжини рядка: захист від нескінченного рядка від зловмисного вузла. */
    public static final int MAX_LINE = 4096;
    /** Розмір блоку передачі файлу. */
    public static final int BLOCK_SIZE = 64 * 1024;

    private static final String SEPARATOR = "\t";

    private Protocol() {
    }

    // ---- Оголошення вузла ----

    /** Вміст UDP-оголошення про вузол. */
    public record Hello(UUID peerId, int tcpPort, String name) {
    }

    public static byte[] hello(Hello hello) {
        return join(MAGIC + " " + HELLO, hello.peerId().toString(), Integer.toString(hello.tcpPort()),
                clean(hello.name())).getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] bye(UUID peerId) {
        return join(MAGIC + " " + BYE, peerId.toString()).getBytes(StandardCharsets.UTF_8);
    }

    /** Повідомлення, отримане по UDP: HELLO або BYE (тоді {@code bye == true}, а порт та ім'я порожні). */
    public record Announcement(UUID peerId, boolean bye, int tcpPort, String name) {
    }

    /** Розбирає UDP-пакет; чужі й пошкоджені пакети повертають {@code null}. */
    public static Announcement parseAnnouncement(byte[] data, int length) {
        String text = new String(data, 0, length, StandardCharsets.UTF_8).strip();
        String[] f = text.split(SEPARATOR, -1);
        try {
            if (f.length == 4 && f[0].equals(MAGIC + " " + HELLO)) {
                int port = Integer.parseInt(f[2]);
                if (port < 1 || port > 65535) {
                    return null;
                }
                return new Announcement(UUID.fromString(f[1]), false, port, f[3]);
            }
            if (f.length == 2 && f[0].equals(MAGIC + " " + BYE)) {
                return new Announcement(UUID.fromString(f[1]), true, 0, "");
            }
        } catch (IllegalArgumentException e) {
            return null;
        }
        return null;
    }

    // ---- TCP ----

    public static String archiveLine(RemoteArchive a) {
        return join(Long.toString(a.id()), clean(a.name()), Long.toString(a.size()), a.sha256());
    }

    public static RemoteArchive parseArchiveLine(String line) throws ProtocolException {
        String[] f = line.split(SEPARATOR, -1);
        if (f.length != 4) {
            throw new ProtocolException("Некоректний опис архіву: " + line);
        }
        try {
            long size = Long.parseLong(f[2]);
            if (size < 0 || !f[3].matches("[0-9a-fA-F]{64}")) {
                throw new ProtocolException("Некоректний опис архіву: " + line);
            }
            return new RemoteArchive(Long.parseLong(f[0]), f[1], size, f[3]);
        } catch (NumberFormatException e) {
            throw new ProtocolException("Некоректний опис архіву: " + line);
        }
    }

    public static String join(String... fields) {
        return String.join(SEPARATOR, fields);
    }

    public static String[] split(String line) {
        return line.split(SEPARATOR, -1);
    }

    public static void writeLine(OutputStream out, String line) throws IOException {
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Читає рядок до {@code \n} побайтово, щоб не захопити дані файлу, які йдуть одразу після заголовка.
     *
     * @throws ProtocolException якщо рядок довший за {@link #MAX_LINE} або потік обірвався
     */
    public static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int b;
        while ((b = in.read()) != '\n') {
            if (b < 0) {
                throw new java.io.EOFException("З'єднання обірвано");
            }
            if (buffer.size() >= MAX_LINE) {
                throw new ProtocolException("Занадто довгий рядок протоколу");
            }
            buffer.write(b);
        }
        String line = buffer.toString(StandardCharsets.UTF_8);
        return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
    }

    /** Прибирає з тексту символи, що зламали б розбір рядка. */
    private static String clean(String text) {
        return text == null ? "" : text.replaceAll("[\\t\\r\\n]", " ");
    }
}
