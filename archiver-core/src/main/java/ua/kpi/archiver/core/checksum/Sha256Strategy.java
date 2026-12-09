package ua.kpi.archiver.core.checksum;

import ua.kpi.archiver.core.model.ChecksumAlgorithm;

public class Sha256Strategy extends MessageDigestStrategy {

    public Sha256Strategy() {
        super("SHA-256");
    }

    @Override
    public ChecksumAlgorithm algorithm() {
        return ChecksumAlgorithm.SHA256;
    }
}
