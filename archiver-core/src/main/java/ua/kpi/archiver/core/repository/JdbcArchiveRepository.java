package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.Archive;
import ua.kpi.archiver.core.model.ArchiveFormat;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public class JdbcArchiveRepository implements ArchiveRepository {

    private final Database db;

    public JdbcArchiveRepository(Database db) {
        this.db = db;
    }

    @Override
    public Archive save(Archive a) {
        Path path = a.getPath().toAbsolutePath().normalize();
        db.update("""
                INSERT INTO archives (name, path, format, size, compression_level, comment, is_multi_volume,
                                      created_at, modified_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (path) DO UPDATE SET
                    name = excluded.name, format = excluded.format, size = excluded.size,
                    compression_level = excluded.compression_level, comment = excluded.comment,
                    is_multi_volume = excluded.is_multi_volume, created_at = excluded.created_at,
                    modified_at = excluded.modified_at
                """, a.getName(), path, a.getFormat(), a.getSize(), a.getCompressionLevel(), a.getComment(),
                a.isMultiVolume(), a.getCreatedAt(), a.getModifiedAt());
        a.setId(db.queryOne("SELECT id FROM archives WHERE path = ?", rs -> rs.getLong(1), path).orElseThrow());
        return a;
    }

    @Override
    public Optional<Archive> findById(long id) {
        return db.queryOne("SELECT * FROM archives WHERE id = ?", JdbcArchiveRepository::map, id);
    }

    @Override
    public Optional<Archive> findByPath(Path path) {
        return db.queryOne("SELECT * FROM archives WHERE path = ?", JdbcArchiveRepository::map,
                path.toAbsolutePath().normalize());
    }

    @Override
    public List<Archive> findRecent(int limit) {
        return db.query("SELECT * FROM archives WHERE last_opened_at IS NOT NULL ORDER BY last_opened_at DESC LIMIT ?",
                JdbcArchiveRepository::map, limit);
    }

    @Override
    public void markOpened(long id, LocalDateTime openedAt) {
        db.update("UPDATE archives SET last_opened_at = ? WHERE id = ?", openedAt, id);
    }

    @Override
    public void delete(long id) {
        db.update("DELETE FROM archives WHERE id = ?", id);
    }

    private static Archive map(ResultSet rs) throws SQLException {
        Archive a = new Archive(Path.of(rs.getString("path")), ArchiveFormat.valueOf(rs.getString("format")));
        a.setId(rs.getLong("id"));
        a.setSize(rs.getLong("size"));
        a.setCompressionLevel(rs.getInt("compression_level"));
        a.setComment(rs.getString("comment"));
        a.setMultiVolume(rs.getInt("is_multi_volume") != 0);
        a.setCreatedAt(Database.dateTime(rs, "created_at"));
        a.setModifiedAt(Database.dateTime(rs, "modified_at"));
        return a;
    }
}
