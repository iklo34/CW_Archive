package ua.kpi.archiver.core.checksum;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import ua.kpi.archiver.core.model.ChecksumAlgorithm;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ChecksumStrategyTest {

    private static String hash(ChecksumAlgorithm algorithm, String text) throws IOException {
        return ChecksumStrategy.of(algorithm)
                .compute(new ByteArrayInputStream(text.getBytes(StandardCharsets.US_ASCII)));
    }

    @ParameterizedTest
    @CsvSource({
            "CRC32,  123456789, cbf43926",
            "CRC32,  '',        00000000",
            "MD5,    '',        d41d8cd98f00b204e9800998ecf8427e",
            "MD5,    abc,       900150983cd24fb0d6963f7d28e17f72",
            "SHA256, abc,       ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    })
    void knownTestVectors(ChecksumAlgorithm algorithm, String input, String expected) throws IOException {
        assertEquals(expected, hash(algorithm, input));
    }

    @Test
    void factoryReturnsMatchingStrategy() {
        for (ChecksumAlgorithm algorithm : ChecksumAlgorithm.values()) {
            assertEquals(algorithm, ChecksumStrategy.of(algorithm).algorithm());
        }
    }

    @Test
    void fileAndStreamGiveSameResult(@TempDir Path dir) throws IOException {
        byte[] data = new byte[200_000];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) (i * 31);
        }
        Path file = Files.write(dir.resolve("data.bin"), data);
        ChecksumStrategy sha = new Sha256Strategy();
        assertEquals(sha.compute(new ByteArrayInputStream(data)), sha.compute(file));
    }

    @Test
    void matchesIgnoresCaseAndSpaces() {
        ChecksumStrategy crc = new Crc32Strategy();
        assertTrue(crc.matches("  CBF43926 ", "cbf43926"));
        assertFalse(crc.matches("cbf43927", "cbf43926"));
        assertFalse(crc.matches(null, "cbf43926"));
    }
}
