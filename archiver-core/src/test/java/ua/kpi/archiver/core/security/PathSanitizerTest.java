package ua.kpi.archiver.core.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PathSanitizerTest {

    @TempDir
    Path dest;

    @Test
    void resolvesNormalEntries() throws IOException {
        Path root = dest.toAbsolutePath().normalize();
        assertEquals(root.resolve("a/b.txt"), PathSanitizer.resolve(dest, "a/b.txt"));
        assertEquals(root.resolve("a/c.txt"), PathSanitizer.resolve(dest, "a/b/../c.txt"));
        assertEquals(root.resolve("dir"), PathSanitizer.resolve(dest, "dir/"));
        assertEquals(root.resolve("x/y"), PathSanitizer.resolve(dest, "x\\y"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../evil.txt", "a/../../evil.txt", "/etc/passwd", "\\windows\\evil.dll",
            "C:/evil.txt", "C:\\evil.txt", "..", "", "./"})
    void rejectsEscapingEntries(String name) {
        assertThrows(IOException.class, () -> PathSanitizer.resolve(dest, name));
    }
}
