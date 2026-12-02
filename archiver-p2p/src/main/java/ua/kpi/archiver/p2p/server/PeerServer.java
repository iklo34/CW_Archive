package ua.kpi.archiver.p2p.server;

import ua.kpi.archiver.core.model.RemoteArchive;
import ua.kpi.archiver.p2p.protocol.Protocol;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * TCP-сервер вузла: віддає перелік спільних архівів і їхній вміст, починаючи з потрібного зміщення
 * (докачування). Кожне з'єднання обслуговується у власному віртуальному потоці й виконує один запит.
 */
public class PeerServer implements Closeable {

    private static final Logger LOG = Logger.getLogger(PeerServer.class.getName());
    private static final int READ_TIMEOUT_MS = 30_000;

    private final SharedArchiveSource source;
    private final ServerSocket socket;
    private final Thread acceptor;

    /** Запускає сервер на порту {@code port} (0 — будь-який вільний). */
    public PeerServer(int port, SharedArchiveSource source) throws IOException {
        this.source = source;
        this.socket = new ServerSocket();
        socket.setReuseAddress(true);
        socket.bind(new InetSocketAddress(port));
        this.acceptor = Thread.ofVirtual().name("p2p-server").start(this::acceptLoop);
    }

    public int getPort() {
        return socket.getLocalPort();
    }

    private void acceptLoop() {
        while (!socket.isClosed()) {
            try {
                Socket client = socket.accept();
                Thread.ofVirtual().name("p2p-connection").start(() -> serve(client));
            } catch (SocketException closed) {
                return;
            } catch (IOException e) {
                LOG.log(Level.FINE, "Помилка прийому з'єднання", e);
            }
        }
    }

    private void serve(Socket client) {
        try (client) {
            client.setSoTimeout(READ_TIMEOUT_MS);
            InputStream in = client.getInputStream();
            OutputStream out = new BufferedOutputStream(client.getOutputStream(), Protocol.BLOCK_SIZE);
            String[] request = Protocol.split(Protocol.readLine(in));
            switch (request[0]) {
                case Protocol.LIST -> sendList(out);
                case Protocol.GET -> sendFile(request, out);
                default -> Protocol.writeLine(out, Protocol.join(Protocol.ERROR, "Невідомий запит"));
            }
            out.flush();
        } catch (IOException e) {
            // Клієнт обірвав з'єднання — звичайна ситуація для докачування.
            LOG.log(Level.FINE, "З'єднання з " + client.getRemoteSocketAddress() + " перервано", e);
        }
    }

    private void sendList(OutputStream out) throws IOException {
        List<RemoteArchive> archives = source.list();
        Protocol.writeLine(out, Protocol.join(Protocol.ARCHIVES, Integer.toString(archives.size())));
        for (RemoteArchive archive : archives) {
            Protocol.writeLine(out, Protocol.archiveLine(archive));
        }
    }

    private void sendFile(String[] request, OutputStream out) throws IOException {
        long id;
        long offset;
        try {
            if (request.length != 3) {
                throw new NumberFormatException();
            }
            id = Long.parseLong(request[1]);
            offset = Long.parseLong(request[2]);
        } catch (NumberFormatException e) {
            Protocol.writeLine(out, Protocol.join(Protocol.ERROR, "Некоректний запит GET"));
            return;
        }
        Optional<Path> file = source.pathOf(id).filter(Files::isRegularFile);
        if (file.isEmpty()) {
            Protocol.writeLine(out, Protocol.join(Protocol.ERROR, "Архів не надано в спільний доступ"));
            return;
        }
        try (SeekableByteChannel channel = Files.newByteChannel(file.get())) {
            long size = channel.size();
            if (offset < 0 || offset > size) {
                Protocol.writeLine(out, Protocol.join(Protocol.ERROR, "Некоректне зміщення " + offset));
                return;
            }
            channel.position(offset);
            Protocol.writeLine(out, Protocol.join(Protocol.DATA, Long.toString(size - offset)));
            java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate(Protocol.BLOCK_SIZE);
            long remaining = size - offset;
            while (remaining > 0) {
                buffer.clear().limit((int) Math.min(buffer.capacity(), remaining));
                int read = channel.read(buffer);
                if (read < 0) {
                    throw new IOException("Файл скоротився під час передачі");
                }
                out.write(buffer.array(), 0, read);
                remaining -= read;
            }
        }
    }

    @Override
    public void close() throws IOException {
        socket.close();
        acceptor.interrupt();
    }
}
