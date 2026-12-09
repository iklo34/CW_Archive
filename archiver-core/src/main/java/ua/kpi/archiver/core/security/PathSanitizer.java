package ua.kpi.archiver.core.security;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Захист від Zip Slip: запис архіву не може вийти за межі папки розпакування. */
public final class PathSanitizer {

    private PathSanitizer() {
    }

    public static Path resolve(Path destination, String entryName) throws IOException {
        String name = entryName.replace('\\', '/');
        if (name.startsWith("/") || (name.length() > 1 && name.charAt(1) == ':')) {
            throw unsafe(entryName);
        }
        Path root = destination.toAbsolutePath().normalize();
        Path target;
        try {
            target = root.resolve(name).normalize();
        } catch (InvalidPathException e) {
            throw unsafe(entryName);
        }
        if (!target.startsWith(root) || target.equals(root)) {
            throw unsafe(entryName);
        }
        return target;
    }

    private static IOException unsafe(String entryName) {
        return new IOException("Небезпечний шлях запису в архіві (можлива атака Zip Slip): " + entryName);
    }
}
