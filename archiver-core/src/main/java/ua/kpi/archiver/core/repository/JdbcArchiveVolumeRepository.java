package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.ArchiveVolume;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class JdbcArchiveVolumeRepository implements ArchiveVolumeRepository {

    private final Database db;

    public JdbcArchiveVolumeRepository(Database db) {
        this.db = db;
    }

    @Override
    public List<ArchiveVolume> replaceAll(long archiveId, List<ArchiveVolume> volumes) {
        db.update("DELETE FROM archive_volumes WHERE archive_id = ?", archiveId);
        List<ArchiveVolume> saved = new ArrayList<>();
        for (ArchiveVolume v : volumes) {
            long id = db.insert("INSERT INTO archive_volumes (archive_id, number, path, size, checksum) VALUES (?, ?, ?, ?, ?)",
                    archiveId, v.number(), v.path().toAbsolutePath(), v.size(), v.checksum());
            saved.add(new ArchiveVolume(id, archiveId, v.number(), v.path(), v.size(), v.checksum()));
        }
        return saved;
    }

    @Override
    public List<ArchiveVolume> findByArchive(long archiveId) {
        return db.query("SELECT * FROM archive_volumes WHERE archive_id = ? ORDER BY number",
                rs -> new ArchiveVolume(rs.getLong("id"), rs.getLong("archive_id"), rs.getInt("number"),
                        Path.of(rs.getString("path")), rs.getLong("size"), rs.getString("checksum")),
                archiveId);
    }
}
