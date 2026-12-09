package ua.kpi.archiver.p2p.client;

import ua.kpi.archiver.core.service.PeerTransport;
import ua.kpi.archiver.core.model.Peer;
import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.p2p.protocol.Protocol;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ProtocolException;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

/**
 * TCP-клієнт вузла: отримує перелік спільних архівів іншого вузла й завантажує їх блоками.
 * Після обриву з'єднання завантаження автоматично продовжується з досягнутого зміщення.
 */
public class PeerClient implements PeerTransport {

    private static final int CONNECT_TIMEOUT_MS = 5_000;
    /** Короткий тайм-аут читання, щоб регулярно перевіряти скасування; обрив визначає {@link #STALL_MS}. */
    private static final int POLL_TIMEOUT_MS = 500;
    private static final long STALL_MS = 30_000;

    private final int attempts;
    private final long retryDelayMs;

    public PeerClient() {
        this(5, 1_000);
    }

    /**
     * @param attempts     скільки разів пробувати з'єднатися й докачати, перш ніж здатися
     * @param retryDelayMs пауза між спробами
     */
    public PeerClient(int attempts, long retryDelayMs) {
        if (attempts < 1) {
            throw new IllegalArgumentException("attempts < 1");
        }
        this.attempts = attempts;
        this.retryDelayMs = retryDelayMs;
    }

    @Override
    public List<RemoteArchive> list(Peer peer) throws IOException {
        try (Socket socket = connect(peer)) {
            socket.setSoTimeout((int) STALL_MS);
            InputStream in = new BufferedInputStream(socket.getInputStream());
            Protocol.writeLine(socket.getOutputStream(), Protocol.LIST);
            String[] header = Protocol.split(Protocol.readLine(in));
            checkError(header);
            if (header.length != 2 || !header[0].equals(Protocol.ARCHIVES)) {
                throw new ProtocolException("Неочікувана відповідь вузла: " + String.join(" ", header));
            }
            int count = parseCount(header[1]);
            List<RemoteArchive> result = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                result.add(Protocol.parseArchiveLine(Protocol.readLine(in)));
            }
            return result;
        }
    }

    @Override
    public void download(Peer peer, RemoteArchive archive, Path partFile, ProgressListener listener,
                         CancellationToken token) throws IOException {
        IOException last = null;
        for (int attempt = 1; attempt <= attempts; attempt++) {
            token.throwIfCancelled();
            long before = currentSize(partFile, archive.size());
            try {
                transfer(peer, archive, partFile, before, listener, token);
                return;
            } catch (ProtocolException e) {
                throw e; // Вузол відмовив — повтор не допоможе.
            } catch (IOException e) {
                last = e;
                if (attempt < attempts) {
                    pause(token);
                }
            }
        }
        throw new IOException("Не вдалося завантажити " + archive.name() + " з вузла " + peer.name()
                + " після " + attempts + " спроб: " + last.getMessage(), last);
    }

    /** Одна спроба: запит GET із поточним зміщенням і дописування даних у кінець файлу. */
    private void transfer(Peer peer, RemoteArchive archive, Path partFile, long offset,
                          ProgressListener listener, CancellationToken token) throws IOException {
        if (offset == archive.size()) {
            listener.onProgress(offset, archive.size());
            return;
        }
        try (Socket socket = connect(peer)) {
            socket.setSoTimeout(POLL_TIMEOUT_MS);
            InputStream in = new BufferedInputStream(socket.getInputStream(), Protocol.BLOCK_SIZE);
            Protocol.writeLine(socket.getOutputStream(),
                    Protocol.join(Protocol.GET, Long.toString(archive.id()), Long.toString(offset)));
            String[] header = Protocol.split(readHeader(in, token));
            checkError(header);
            if (header.length != 2 || !header[0].equals(Protocol.DATA)) {
                throw new ProtocolException("Неочікувана відповідь вузла: " + String.join(" ", header));
            }
            long length = parseLength(header[1]);
            if (offset + length != archive.size()) {
                throw new ProtocolException("Розмір файлу на вузлі змінився: очікувалося "
                        + archive.size() + " Б");
            }
            try (OutputStream out = Files.newOutputStream(partFile, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {
                byte[] buffer = new byte[Protocol.BLOCK_SIZE];
                long done = offset;
                long lastData = System.currentTimeMillis();
                listener.onProgress(done, archive.size());
                while (done < archive.size()) {
                    if (token.isCancelled()) {
                        throw new CancellationException("Завантаження скасовано користувачем");
                    }
                    int read;
                    try {
                        read = in.read(buffer, 0, (int) Math.min(buffer.length, archive.size() - done));
                    } catch (SocketTimeoutException idle) {
                        if (System.currentTimeMillis() - lastData > STALL_MS) {
                            throw new IOException("Вузол не надсилає дані понад " + STALL_MS / 1000 + " с");
                        }
                        continue;
                    }
                    if (read < 0) {
                        throw new IOException("З'єднання обірвано на " + done + " з " + archive.size() + " Б");
                    }
                    out.write(buffer, 0, read);
                    done += read;
                    lastData = System.currentTimeMillis();
                    listener.onProgress(done, archive.size());
                }
            }
        }
    }

    /** Читає рядок заголовка, перевіряючи скасування, поки вузол готує відповідь. */
    private static String readHeader(InputStream in, CancellationToken token) throws IOException {
        long start = System.currentTimeMillis();
        while (true) {
            token.throwIfCancelled();
            try {
                in.mark(Protocol.MAX_LINE + 2);
                return Protocol.readLine(in);
            } catch (SocketTimeoutException e) {
                in.reset();
                if (System.currentTimeMillis() - start > STALL_MS) {
                    throw new IOException("Вузол не відповідає");
                }
            }
        }
    }

    private static Socket connect(Peer peer) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(peer.ipAddress(), peer.port()), CONNECT_TIMEOUT_MS);
            return socket;
        } catch (IOException e) {
            socket.close();
            throw new IOException("Не вдалося з'єднатися з вузлом " + peer.name() + " ("
                    + peer.ipAddress() + ":" + peer.port() + ")", e);
        }
    }

    /** Розмір уже завантаженої частини; некоректна частина (більша за файл) видаляється. */
    private static long currentSize(Path partFile, long expected) throws IOException {
        if (!Files.exists(partFile)) {
            return 0;
        }
        long size = Files.size(partFile);
        if (size > expected) {
            Files.delete(partFile);
            return 0;
        }
        return size;
    }

    private void pause(CancellationToken token) {
        long until = System.currentTimeMillis() + retryDelayMs;
        while (System.currentTimeMillis() < until) {
            token.throwIfCancelled();
            try {
                Thread.sleep(Math.min(100, Math.max(1, until - System.currentTimeMillis())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CancellationException("Завантаження перервано");
            }
        }
    }

    private static void checkError(String[] header) throws ProtocolException {
        if (header.length >= 1 && header[0].equals(Protocol.ERROR)) {
            throw new ProtocolException("Вузол відмовив: " + (header.length > 1 ? header[1] : "невідома помилка"));
        }
    }

    private static int parseCount(String text) throws ProtocolException {
        try {
            int count = Integer.parseInt(text);
            if (count < 0 || count > 100_000) {
                throw new NumberFormatException();
            }
            return count;
        } catch (NumberFormatException e) {
            throw new ProtocolException("Некоректна кількість архівів: " + text);
        }
    }

    private static long parseLength(String text) throws ProtocolException {
        try {
            long length = Long.parseLong(text);
            if (length < 0) {
                throw new NumberFormatException();
            }
            return length;
        } catch (NumberFormatException e) {
            throw new ProtocolException("Некоректна довжина даних: " + text);
        }
    }
}
