package ua.kpi.archiver.core.model;

/** Алгоритми контрольних сум. */
public enum ChecksumAlgorithm {
    CRC32("CRC-32"),
    MD5("MD5"),
    SHA256("SHA-256");

    private final String displayName;

    ChecksumAlgorithm(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
