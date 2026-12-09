package ua.kpi.archiver.core.model;

public record RemoteArchive(long id, String name, long size, String sha256) {
}
