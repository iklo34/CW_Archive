package ua.kpi.archiver.core.checksum;

import ua.kpi.archiver.core.model.ChecksumAlgorithm;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.CRC32;

/** CRC-32 на основі {@link CRC32}; результат — 8 hex-цифр. */
public class Crc32Strategy implements ChecksumStrategy {

    @Override
    public ChecksumAlgorithm algorithm() {
        return ChecksumAlgorithm.CRC32;
    }

    @Override
    public String compute(InputStream in) throws IOException {
        CRC32 crc = new CRC32();
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = in.read(buffer)) != -1) {
            crc.update(buffer, 0, read);
        }
        return String.format("%08x", crc.getValue());
    }
}
