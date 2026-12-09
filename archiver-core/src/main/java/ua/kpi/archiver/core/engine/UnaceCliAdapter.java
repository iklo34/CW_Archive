package ua.kpi.archiver.core.engine;

import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.content.EntryVerifier;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Адаптер консольних утиліт ace і unace. */
public class UnaceCliAdapter implements ArchiveEngine {

    private static final Pattern LINE = Pattern.compile(
            "^\\s*(\\d{1,2})\\.(\\d{1,2})\\.(\\d{2,4})\\s*[|│]\\s*(\\d{1,2}):(\\d{2})\\s*[|│]\\s*(\\d+)\\s*[|│]"
                    + "\\s*(\\d+)\\s*[|│]\\s*\\d+%\\s*[|│]\\s*(.+)$");

    private static final Charset CHARSET = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")
            ? Charset.forName("IBM866") : StandardCharsets.UTF_8;

    private final Path unace;
    private final Path ace;
    private final ProcessRunner runner;

    public UnaceCliAdapter(Path unace, Path ace, ProcessRunner runner) {
        this.unace = unace;
        this.ace = ace;
        this.runner = runner;
    }

    public static UnaceCliAdapter detect() {
        ToolPaths tools = ToolPaths.detect();
        return new UnaceCliAdapter(tools.unace(), tools.ace(), new ProcessRunner());
    }

    public boolean canRead() {
        return unace != null;
    }

    public boolean canCreate() {
        return ace != null;
    }

    @Override
    public FolderEntry list(Path archive) throws IOException {
        return parseListing(run(reader(), List.of("v", "-y", archive.toAbsolutePath().toString()), null,
                CancellationToken.NONE));
    }

    @Override
    public void extract(Path archive, Collection<String> entries, Path destination,
                        ProgressListener listener, CancellationToken token) throws IOException {
        EntrySupport.checkSafeToExtract(list(archive), entries, destination);
        Files.createDirectories(destination);
        List<String> args = new ArrayList<>(List.of("x", "-y", archive.toAbsolutePath().toString(),
                destination.toAbsolutePath() + File.separator));
        args.addAll(EntrySupport.cliPatterns(entries));
        listener.onProgress(0, -1);
        run(reader(), args, null, token);
        listener.onProgress(1, 1);
    }

    @Override
    public void create(Path archive, List<Path> sources, CreateOptions options,
                       ProgressListener listener, CancellationToken token) throws IOException {
        if (ace == null) {
            throw new IOException("Для створення ACE-архівів потрібен консольний ACE 2.x. Вкажіть шлях у налаштуваннях.");
        }
        String level = "-m" + Math.round(options.compressionLevel() * 5 / 9.0f);
        listener.onProgress(0, -1);
        for (Path source : sources) {
            Path abs = source.toAbsolutePath().normalize();
            List<String> args = new ArrayList<>(List.of("a", "-y", level));
            if (Files.isDirectory(abs)) {
                args.add("-r");
            }
            args.add(archive.toAbsolutePath().toString());
            args.add(abs.getFileName().toString());
            run(ace, args, abs.getParent(), token);
        }
        listener.onProgress(1, 1);
    }

    @Override
    public void add(Path archive, Path output, List<Path> sources, String targetFolder, int compressionLevel,
                    ProgressListener listener, CancellationToken token) {
        throw new UnsupportedOperationException("Зміна ACE-архівів не підтримується");
    }

    @Override
    public void delete(Path archive, Path output, Collection<String> entries,
                       ProgressListener listener, CancellationToken token) {
        throw new UnsupportedOperationException("Зміна ACE-архівів не підтримується");
    }

    @Override
    public void updateMetadata(Path archive, Path output, FolderEntry root, String comment,
                               CancellationToken token) {
        throw new UnsupportedOperationException("Редагування метаданих ACE-архівів не підтримується");
    }

    @Override
    public List<Path> split(Path archive, Path destDir, long partSize,
                            ProgressListener listener, CancellationToken token) {
        throw new UnsupportedOperationException("Розбиття ACE-архівів не підтримується");
    }

    @Override
    public void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token) {
        throw new UnsupportedOperationException("Об'єднання томів ACE не підтримується");
    }

    static FolderEntry parseListing(String output) {
        FolderEntry root = FolderEntry.root();
        for (String line : output.split("\\R")) {
            Matcher m = LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            int year = Integer.parseInt(m.group(3));
            if (year < 100) {
                year += year < 80 ? 2000 : 1900;
            }
            LocalDateTime time = LocalDateTime.of(year, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1)),
                    Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
            String name = m.group(8).strip();
            root.insert(new FileEntry(name, Long.parseLong(m.group(7)), Long.parseLong(m.group(6)),
                    time, null, FileEntry.NO_CRC));
        }
        return root;
    }

    @Override
    public EntryVerifier openVerifier(Path archive, CancellationToken token) throws IOException {
        ProcessRunner.Result result = execute(reader(), List.of("t", "-y", archive.toAbsolutePath().toString()),
                null, token);
        return new CliTestVerifier(result, "ACE: помилка перевірки (код " + result.exitCode() + ")");
    }

    private ProcessRunner.Result execute(Path tool, List<String> args, Path workDir, CancellationToken token)
            throws IOException {
        List<String> command = new ArrayList<>();
        command.add(tool.toString());
        command.addAll(args);
        return runner.run(command, workDir, CHARSET, token, fragment -> { });
    }

    private String run(Path tool, List<String> args, Path workDir, CancellationToken token) throws IOException {
        ProcessRunner.Result result = execute(tool, args, workDir, token);
        if (result.exitCode() != 0) {
            List<String> lines = result.output().lines().map(String::strip).filter(s -> !s.isEmpty()).toList();
            String tail = String.join("\n", lines.subList(Math.max(0, lines.size() - 5), lines.size()));
            throw new IOException("ACE: помилка утиліти (код " + result.exitCode() + ")" + (tail.isEmpty() ? "" : ":\n" + tail));
        }
        return result.output();
    }

    private Path reader() throws IOException {
        if (unace == null) {
            throw new IOException("Не знайдено утиліти unace. Вкажіть шлях до неї в налаштуваннях.");
        }
        return unace;
    }
}
