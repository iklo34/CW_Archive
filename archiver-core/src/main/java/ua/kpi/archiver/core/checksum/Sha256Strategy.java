package ua.kpi.archiver.core.checksum;

import ua.kpi.archiver.core.model.ChecksumAlgorithm;

/** SHA-256 (256 біт); використовується також для перевірки файлів, отриманих по P2P. */
public class Sha256Strategy extends MessageDigestStrategy {

    public Sha256Strategy() {
        super("SHA-256");
    }

    @Override
    public ChecksumAlgorithm algorithm() {
        return ChecksumAlgorithm.SHA256;
    }
}
