package ua.kpi.archiver.core.adapter;

import ua.kpi.archiver.core.model.ArchiveEntry;
import ua.kpi.archiver.core.model.FileEntry;
import ua.kpi.archiver.core.model.FolderEntry;
import ua.kpi.archiver.core.progress.CancellationToken;
import ua.kpi.archiver.core.progress.ProgressListener;
import ua.kpi.archiver.core.security.PasswordRequiredException;
import ua.kpi.archiver.core.security.PasswordVault;
import ua.kpi.archiver.core.split.VolumeSplitter;
import ua.kpi.archiver.core.visitor.EntryVerifier;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Адаптер RAR поверх консольних утиліт {@code rar} (читання і запис) та {@code unrar} (лише читання).
 * Вивід утиліт локалізований, тому розбирається не за назвами полів, а за структурою
 * докладного списку {@code rar v}.
 */
public class RarCliAdapter implements ArchiveEngine {

    /** Рядок списку: атрибути, розмір, стиснутий розмір, ступінь, дата, час, решта (CRC та ім'я). */
    private static final Pattern LINE = Pattern.compile(
            "^\\s*\\*?\\s*(\\S+)\\s+(\\d+)\\s+(\\d+)\\s+\\S+\\s+(\\d{4}-\\d{2}-\\d{2})\\s+(\\d{2}:\\d{2})\\s+(.*)$");
    private static final Pattern CRC_AND_NAME = Pattern.compile("^([0-9A-Fa-f]{8})\\s+(.+)$");
    private static final Pattern PERCENT = Pattern.compile("(\\d{1,3})%");
    /** Рядок зашифрованого запису в докладному списку. */
    private static final Pattern ENCRYPTED = Pattern.compile("(?m)^\\s*\\*\\s");
    private static final int CHECKSUM_ERROR = 3;
    private static final int WRONG_PASSWORD = 11;

    private final Path rar;
    private final Path unrar;
    private final ProcessRunner runner;
    private final PasswordVault passwords;

    /**
     * @param rar   шлях до {@code rar} або {@code null}, якщо утиліта недоступна
     * @param unrar шлях до {@code unrar} або {@code null}
     */
    public RarCliAdapter(Path rar, Path unrar, ProcessRunner runner, PasswordVault passwords) {
        this.rar = rar;
        this.unrar = unrar;
        this.runner = runner;
        this.passwords = passwords;
    }

    /** Шукає утиліти в PATH і папці WinRAR. */
    public static RarCliAdapter detect(PasswordVault passwords) {
        ToolPaths tools = ToolPaths.detect();
        return new RarCliAdapter(tools.rar(), tools.unrar(), new ProcessRunner(), passwords);
    }

    public boolean canRead() {
        return rar != null || unrar != null;
    }

    public boolean canWrite() {
        return rar != null;
    }

    @Override
    public FolderEntry list(Path archive) throws IOException {
        return parseVerboseListing(listing(archive, archive));
    }

    @Override
    public void create(Path archive, List<Path> sources, CreateOptions options,
                       ProgressListener listener, CancellationToken token) throws IOException {
        List<String> switches = new ArrayList<>(List.of("a", "-r0", "-ep1", "-m" + rarLevel(options.compressionLevel())));
        Path commentFile = null;
        try {
            if (options.comment() != null && !options.comment().isBlank()) {
                commentFile = Files.createTempFile("archiver-comment", ".txt");
                Files.writeString(commentFile, options.comment(), StandardCharsets.UTF_8);
                switches.add("-scfc");
                switches.add("-z" + commentFile);
            }
            run(writer(), switches, archive, null, toArgs(sources), listener, token);
        } finally {
            if (commentFile != null) {
                Files.deleteIfExists(commentFile);
            }
        }
    }

    @Override
    public void extract(Path archive, Collection<String> entries, Path destination,
                        ProgressListener listener, CancellationToken token) throws IOException {
        // rar сам відкидає небезпечні шляхи, але імена додатково перевіряються до розпакування.
        EntrySupport.checkSafeToExtract(list(archive), entries, destination);
        Files.createDirectories(destination);
        List<String> args = new ArrayList<>(EntrySupport.cliPatterns(entries));
        args.add(destination.toAbsolutePath() + File.separator);
        run(reader(), List.of("x", "-o+"), archive, archive, args, listener, token);
    }

    @Override
    public void add(Path archive, Path output, List<Path> sources, String targetFolder, int compressionLevel,
                    ProgressListener listener, CancellationToken token) throws IOException {
        Path tool = writer();
        String encryption = encryptionSwitch(archive, archive, token);
        Files.copy(archive, output, StandardCopyOption.REPLACE_EXISTING);
        List<String> switches = new ArrayList<>(List.of("a", "-r0", "-ep1", "-m" + rarLevel(compressionLevel)));
        String folder = ArchiveEntry.normalize(targetFolder);
        if (!folder.isEmpty()) {
            switches.add("-ap" + EntrySupport.toNative(folder));
        }
        if (encryption != null) {
            switches.add(encryption);
        }
        run(tool, switches, output, null, toArgs(sources), listener, token);
    }

    @Override
    public void delete(Path archive, Path output, Collection<String> entries,
                       ProgressListener listener, CancellationToken token) throws IOException {
        Path tool = writer();
        if (entries.isEmpty()) {
            throw new IllegalArgumentException("Не вказано записи для видалення");
        }
        Files.copy(archive, output, StandardCopyOption.REPLACE_EXISTING);
        run(tool, List.of("d"), output, archive, EntrySupport.cliPatterns(entries), listener, token);
        if (!Files.exists(output)) {
            throw new IOException("Неможливо видалити всі записи: архів RAR не може бути порожнім");
        }
    }

    /** Розбирає вивід {@code rar v}: записи розташовані між першими двома рядками з дефісів. */
    static FolderEntry parseVerboseListing(String output) {
        FolderEntry root = FolderEntry.root();
        int separators = 0;
        for (String line : output.split("\\R")) {
            if (line.startsWith("-----------")) {
                separators++;
                continue;
            }
            if (separators != 1) {
                continue;
            }
            Matcher m = LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            String attrs = m.group(1);
            boolean directory = attrs.contains("D") || attrs.startsWith("d");
            LocalDateTime time = LocalDateTime.of(LocalDate.parse(m.group(4)), LocalTime.parse(m.group(5)));
            String rest = m.group(6).strip();
            String attributes = attrs.startsWith("-") || attrs.startsWith("d") ? attrs.substring(1) : attrs;
            if (directory) {
                root.insert(new FolderEntry(rest, time, attributes));
                continue;
            }
            long crc = FileEntry.NO_CRC;
            String name = rest;
            Matcher c = CRC_AND_NAME.matcher(rest);
            if (c.matches()) {
                crc = Long.parseLong(c.group(1), 16);
                name = c.group(2);
            }
            root.insert(new FileEntry(name, Long.parseLong(m.group(2)), Long.parseLong(m.group(3)),
                    time, attributes, crc));
        }
        return root;
    }

    /** Рівень 0–9 переводиться у шкалу rar -m0…-m5. */
    static int rarLevel(int level) {
        return Math.round(level * 5 / 9.0f);
    }

    /**
     * Штатні томи RAR ({@code ім'я.partN.rar}). RAR не вміє переділити готовий архів, тому вміст
     * розпаковується в тимчасову папку і пакується заново з ключем {@code -v}; коментар зберігається.
     */
    @Override
    public List<Path> split(Path archive, Path destDir, long partSize,
                            ProgressListener listener, CancellationToken token) throws IOException {
        writer();
        VolumeSplitter.checkPartSize(partSize);
        Files.createDirectories(destDir);
        String base = EntrySupport.baseName(archive, ".rar");
        Pattern volumes = Pattern.compile(Pattern.quote(base) + "\\.part(\\d+)\\.rar", Pattern.CASE_INSENSITIVE);
        try {
            repack(archive, archive, destDir.resolve(base + ".rar"), List.of("-v" + partSize + "b"), listener, token);
        } catch (IOException | RuntimeException e) {
            VolumeSplitter.deleteAll(VolumeSplitter.listVolumes(destDir, volumes));
            throw e;
        }
        List<Path> parts = VolumeSplitter.listVolumes(destDir, volumes);
        return parts.isEmpty() ? List.of(destDir.resolve(base + ".rar")) : parts;
    }

    /** Об'єднує томи: rar сам читає всі томи, починаючи з першого, а результат пакується в один файл. */
    @Override
    public void merge(Path anyVolume, Path output, ProgressListener listener, CancellationToken token)
            throws IOException {
        String base = EntrySupport.baseName(anyVolume.resolveSibling(VolumeSplitter.mergedName(anyVolume)), ".rar");
        Pattern volumes = Pattern.compile(Pattern.quote(base) + "\\.part(\\d+)\\.rar", Pattern.CASE_INSENSITIVE);
        List<Path> parts = VolumeSplitter.listVolumes(anyVolume.toAbsolutePath().getParent(), volumes);
        if (parts.isEmpty()) {
            throw new IOException("Не знайдено томів " + base + ".partN.rar");
        }
        repack(parts.getFirst(), anyVolume, output, List.of(), listener, token);
    }

    private void repack(Path source, Path passwordKey, Path target, List<String> extraSwitches,
                        ProgressListener listener, CancellationToken token) throws IOException {
        Path tool = writer();
        String encryption = encryptionSwitch(source, passwordKey, token);
        Path temp = Files.createTempDirectory("archiver-repack");
        Path commentFile = null;
        try {
            run(reader(), List.of("x", "-o+"), source, passwordKey, List.of(temp.toAbsolutePath() + File.separator),
                    ProgressListener.NONE, token);
            List<String> switches = new ArrayList<>(List.of("a", "-r0", "-ep1", "-m3"));
            switches.addAll(extraSwitches);
            if (encryption != null) {
                switches.add(encryption);
            }
            String comment = readComment(source, passwordKey);
            if (comment != null && !comment.isBlank()) {
                commentFile = Files.createTempFile("archiver-comment", ".txt");
                Files.writeString(commentFile, comment, StandardCharsets.UTF_8);
                switches.add("-scfc");
                switches.add("-z" + commentFile);
            }
            List<Path> children;
            try (java.util.stream.Stream<Path> list = Files.list(temp)) {
                children = list.toList();
            }
            run(tool, switches, target, null, toArgs(children), listener, token);
        } finally {
            EntrySupport.deleteRecursively(temp);
            if (commentFile != null) {
                Files.deleteIfExists(commentFile);
            }
        }
    }

    /** Коментар читається командою {@code cw} у файл: це не залежить від мови виводу утиліти. */
    @Override
    public String readComment(Path archive) throws IOException {
        return readComment(archive, archive);
    }

    private String readComment(Path archive, Path passwordKey) throws IOException {
        Path file = Files.createTempFile("archiver-comment", ".txt");
        try {
            Files.delete(file);
            run(reader(), List.of("cw", "-scfc"), archive, passwordKey, List.of(file.toString()),
                    ProgressListener.NONE, CancellationToken.NONE);
            if (!Files.exists(file)) {
                return null;
            }
            String comment = Files.readString(file, StandardCharsets.UTF_8);
            return comment.startsWith("﻿") ? comment.substring(1) : comment;
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /** RAR дозволяє змінити лише коментар; порожній коментар видаляє наявний. */
    @Override
    public void updateMetadata(Path archive, Path output, FolderEntry root, String comment,
                               CancellationToken token) throws IOException {
        Path tool = writer();
        Files.copy(archive, output, StandardCopyOption.REPLACE_EXISTING);
        Path file = Files.createTempFile("archiver-comment", ".txt");
        try {
            Files.writeString(file, comment == null ? "" : comment, StandardCharsets.UTF_8);
            run(tool, List.of("c", "-scfc", "-z" + file), output, archive, List.of(), ProgressListener.NONE, token);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    @Override
    public EntryVerifier openVerifier(Path archive, CancellationToken token) throws IOException {
        ProcessRunner.Result result = execute(reader(), List.of("t"), archive, archive, List.of(),
                ProgressListener.NONE, token);
        return new CliTestVerifier(result, "RAR: " + describe(result.exitCode()));
    }

    private String listing(Path archive, Path passwordKey) throws IOException {
        return run(reader(), List.of("v"), archive, passwordKey, List.of(), ProgressListener.NONE, CancellationToken.NONE);
    }

    /**
     * Ключ команди {@code a}, який зберігає шифрування архіву: {@code -hp}, якщо зашифровано й імена файлів,
     * або {@code -p}. Пароль спершу перевіряється, бо {@code a} прийняла б будь-який.
     *
     * @return {@code null}, якщо архів не зашифровано
     */
    private String encryptionSwitch(Path archive, Path passwordKey, CancellationToken token) throws IOException {
        if (!ENCRYPTED.matcher(listing(archive, passwordKey)).find()) {
            return null;
        }
        run(reader(), List.of("t"), archive, passwordKey, List.of(), ProgressListener.NONE, token);
        boolean headers = execute(reader(), List.of("v"), archive, null, List.of(),
                ProgressListener.NONE, token).exitCode() == WRONG_PASSWORD;
        return (headers ? "-hp" : "-p") + passwords.get(passwordKey);
    }

    private String run(Path tool, List<String> switches, Path archive, Path passwordKey, List<String> args,
                       ProgressListener listener, CancellationToken token) throws IOException {
        ProcessRunner.Result result = execute(tool, switches, archive, passwordKey, args, listener, token);
        if (result.exitCode() != 0) {
            throw new IOException("RAR: " + describe(result.exitCode()) + " (код " + result.exitCode() + ")"
                    + lastLines(result.output()));
        }
        return result.output();
    }

    /**
     * @param passwordKey архів, чий пароль передати утиліті (копія архіву має інший шлях), або {@code null} — без пароля
     * @throws PasswordRequiredException якщо пароль {@code passwordKey} не задано або він неправильний
     */
    private ProcessRunner.Result execute(Path tool, List<String> switches, Path archive, Path passwordKey,
                                         List<String> args, ProgressListener listener, CancellationToken token)
            throws IOException {
        List<String> command = new ArrayList<>();
        command.add(tool.toString());
        command.add(switches.getFirst());
        command.addAll(List.of("-scfr", "-idcd", "-y"));
        String password = passwordKey == null ? null : passwords.get(passwordKey);
        if (password != null && (password.isEmpty() || password.equals("-") || password.contains("\""))) {
            // Порожній пароль і «-» rar трактує як інші ключі, а лапки псують командний рядок Windows.
            passwords.forget(passwordKey);
            throw new IOException("Такий пароль неможливо передати утиліті rar");
        }
        if (!switches.getFirst().equals("a")) {
            // -p- означає «не запитувати пароль»; у команді a воно задало б пароль «-».
            command.add(password == null ? "-p-" : "-p" + password);
        }
        command.addAll(switches.subList(1, switches.size()));
        command.add("--");
        command.add(archive.toAbsolutePath().toString());
        command.addAll(args);
        Consumer<String> progress = fragment -> {
            Matcher m = PERCENT.matcher(fragment);
            if (m.find()) {
                listener.onProgress(Integer.parseInt(m.group(1)), 100);
            }
        };
        ProcessRunner.Result result = runner.run(command, StandardCharsets.UTF_8, token, progress);
        int exitCode = result.exitCode();
        if (password != null && (exitCode == WRONG_PASSWORD || exitCode == CHECKSUM_ERROR)) {
            // Старий RAR 4 про неправильний пароль повідомляє помилкою контрольної суми.
            passwords.forget(passwordKey);
        }
        if (passwordKey != null && exitCode == WRONG_PASSWORD) {
            throw new PasswordRequiredException(passwordKey, password != null);
        }
        return result;
    }

    private Path reader() throws IOException {
        return Optional.ofNullable(rar).or(() -> Optional.ofNullable(unrar))
                .orElseThrow(() -> new IOException(
                        "Не знайдено утиліти rar або unrar. Вкажіть шлях до неї в налаштуваннях."));
    }

    private Path writer() throws IOException {
        if (rar == null) {
            throw new IOException("Для зміни архівів RAR потрібна утиліта rar з WinRAR. Вкажіть шлях у налаштуваннях.");
        }
        return rar;
    }

    private static List<String> toArgs(List<Path> sources) {
        return sources.stream().map(p -> p.toAbsolutePath().normalize().toString()).toList();
    }

    private static String describe(int exitCode) {
        return switch (exitCode) {
            case 1 -> "попередження: деякі файли не оброблено";
            case 2 -> "критична помилка";
            case 3 -> "помилка контрольної суми, дані пошкоджені";
            case 4 -> "архів заблоковано від змін";
            case 5 -> "помилка запису на диск";
            case 6 -> "помилка відкриття файлу";
            case 7 -> "неправильні параметри командного рядка";
            case 8 -> "недостатньо пам'яті";
            case 9 -> "помилка створення файлу";
            case 10 -> "не знайдено файлів за вказаними іменами";
            case 11 -> "невірний пароль";
            case 255 -> "операцію перервано";
            default -> "невідома помилка";
        };
    }

    private static String lastLines(String output) {
        List<String> lines = output.lines().map(String::strip).filter(s -> !s.isEmpty()).toList();
        if (lines.isEmpty()) {
            return "";
        }
        return ":\n" + String.join("\n", lines.subList(Math.max(0, lines.size() - 5), lines.size()));
    }
}
