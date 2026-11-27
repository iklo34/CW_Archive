package ua.kpi.archiver.core.checksum;

import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Спільна реалізація для хешів з {@link MessageDigest}. */
abstract class MessageDigestStrategy implements ChecksumStrategy {

    private final String jcaName;

    protected MessageDigestStrategy(String jcaName) {
        this.jcaName = jcaName;
    }

    @Override
    public String compute(InputStream in) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance(jcaName);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("JVM не підтримує " + jcaName, e);
        }
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = in.read(buffer)) != -1) {
            digest.update(buffer, 0, read);
        }
        return HexFormat.of().formatHex(digest.digest());
    }
}
