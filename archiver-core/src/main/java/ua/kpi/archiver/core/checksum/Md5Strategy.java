package ua.kpi.archiver.core.checksum;

import ua.kpi.archiver.core.model.ChecksumAlgorithm;

/** MD5 (128 біт). */
public class Md5Strategy extends MessageDigestStrategy {

    public Md5Strategy() {
        super("MD5");
    }

    @Override
    public ChecksumAlgorithm algorithm() {
        return ChecksumAlgorithm.MD5;
    }
}
