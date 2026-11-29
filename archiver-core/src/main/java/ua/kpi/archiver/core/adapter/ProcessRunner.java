package ua.kpi.archiver.core.adapter;

import ua.kpi.archiver.core.progress.CancellationToken;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Запускає консольну утиліту, збирає її вивід (stdout + stderr) і підтримує скасування.
 * Вивід передається слухачу фрагментами, розділеними {@code \r}, {@code \n} або {@code \b},
 * щоб можна було відстежувати відсотки виконання, які утиліти оновлюють в одному рядку.
 */
public class ProcessRunner {

    /** Скільки останніх символів виводу зберігається для повідомлень про помилки. */
    private static final int MAX_OUTPUT = 64 * 1024;

    public record Result(int exitCode, String output) {
    }

    public Result run(List<String> command, Charset charset, CancellationToken token,
                      Consumer<String> fragmentListener) throws IOException {
        return run(command, null, charset, token, fragmentListener);
    }

    /** @param workDir робоча папка процесу або {@code null} для поточної */
    public Result run(List<String> command, Path workDir, Charset charset, CancellationToken token,
                      Consumer<String> fragmentListener) throws IOException {
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        if (workDir != null) {
            builder.directory(workDir.toFile());
        }
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new IOException("Не вдалося запустити " + command.getFirst() + ": " + e.getMessage(), e);
        }
        process.getOutputStream().close();
        StringBuilder output = new StringBuilder();
        Thread reader = Thread.ofVirtual().start(() -> readOutput(process.getInputStream(), charset, output, fragmentListener));
        try {
            while (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                if (token.isCancelled()) {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly();
                    process.waitFor();
                    token.throwIfCancelled();
                }
            }
            reader.join();
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Очікування процесу перервано", e);
        }
        synchronized (output) {
            return new Result(process.exitValue(), output.toString());
        }
    }

    private static void readOutput(InputStream in, Charset charset, StringBuilder output, Consumer<String> listener) {
        try (Reader r = new InputStreamReader(in, charset)) {
            StringBuilder fragment = new StringBuilder();
            int c;
            while ((c = r.read()) != -1) {
                synchronized (output) {
                    output.append((char) c);
                    if (output.length() > MAX_OUTPUT) {
                        output.delete(0, output.length() - MAX_OUTPUT);
                    }
                }
                if (c == '\r' || c == '\n' || c == '\b') {
                    if (!fragment.isEmpty()) {
                        listener.accept(fragment.toString());
                        fragment.setLength(0);
                    }
                } else {
                    fragment.append((char) c);
                }
            }
            if (!fragment.isEmpty()) {
                listener.accept(fragment.toString());
            }
        } catch (IOException ignored) {
            // Процес завершено або знищено — решта виводу не потрібна.
        }
    }
}
