package ua.kpi.archiver.core.model;

/** Типи операцій, що записуються в журнал. */
public enum OperationType {
    CREATE, OPEN, ADD, DELETE, EXTRACT, EDIT_METADATA, TEST, CHECKSUM, SPLIT, MERGE, SHARE, DOWNLOAD
}
