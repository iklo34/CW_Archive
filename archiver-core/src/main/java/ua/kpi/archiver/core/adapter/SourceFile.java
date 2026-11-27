package ua.kpi.archiver.core.adapter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Файл або папка з файлової системи разом з іменем, під яким вони потрапляють в архів.
 *
 * @param entryName шлях усередині архіву з роздільником {@code /}, без кінцевого слеша
 */
record SourceFile(Path path, String entryName, boolean directory, long size) {

    /** Розгортає вибрані джерела в плаский список: кожне джерело йде в корінь архіву під своїм іменем. */
    static List<SourceFile> collect(List<Path> sources) throws IOException {
        List<SourceFile> result = new ArrayList<>();
        for (Path source : sources) {
            Path base = source.toAbsolutePath().normalize().getParent();
            try (Stream<Path> walk = Files.walk(source)) {
                for (Path p : walk.sorted().toList()) {
                    Path abs = p.toAbsolutePath().normalize();
                    String name = (base == null ? abs : base.relativize(abs)).toString().replace('\\', '/');
                    boolean dir = Files.isDirectory(p);
                    result.add(new SourceFile(p, name, dir, dir ? 0 : Files.size(p)));
                }
            }
        }
        return result;
    }

    static long totalSize(List<SourceFile> files) {
        return files.stream().mapToLong(SourceFile::size).sum();
    }
}
