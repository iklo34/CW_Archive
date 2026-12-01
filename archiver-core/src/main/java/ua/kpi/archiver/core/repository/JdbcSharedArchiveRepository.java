package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.SharedArchive;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public class JdbcSharedArchiveRepository implements SharedArchiveRepository {

    private final Database db;

    public JdbcSharedArchiveRepository(Database db) {
        this.db = db;
    }

    @Override
    public SharedArchive share(long archiveId, String sha256) {
        db.update("""
                INSERT INTO shared_archives (archive_id, shared_at, sha256, is_active) VALUES (?, ?, ?, 1)
                ON CONFLICT (archive_id) DO UPDATE SET shared_at = excluded.shared_at, sha256 = excluded.sha256,
                    is_active = 1
                """, archiveId, LocalDateTime.now(), sha256);
        return findByArchive(archiveId).orElseThrow();
    }

    @Override
    public void unshare(long archiveId) {
        db.update("UPDATE shared_archives SET is_active = 0 WHERE archive_id = ?", archiveId);
    }

    @Override
    public Optional<SharedArchive> findByArchive(long archiveId) {
        return db.queryOne("SELECT * FROM shared_archives WHERE archive_id = ?", JdbcSharedArchiveRepository::map, archiveId);
    }

    @Override
    public List<SharedArchive> findActive() {
        return db.query("SELECT * FROM shared_archives WHERE is_active = 1 ORDER BY shared_at DESC",
                JdbcSharedArchiveRepository::map);
    }

    private static SharedArchive map(ResultSet rs) throws SQLException {
        return new SharedArchive(rs.getLong("id"), rs.getLong("archive_id"), Database.dateTime(rs, "shared_at"),
                rs.getString("sha256"), rs.getInt("is_active") != 0);
    }
}
