package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.Direction;
import ua.kpi.archiver.core.model.OperationStatus;
import ua.kpi.archiver.core.model.TransferSession;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public class JdbcTransferSessionRepository implements TransferSessionRepository {

    private final Database db;

    public JdbcTransferSessionRepository(Database db) {
        this.db = db;
    }

    @Override
    public TransferSession save(TransferSession s) {
        if (s.id() == null) {
            long id = db.insert("INSERT INTO transfer_sessions (archive_id, peer_id, direction, started_at, bytes_transferred, status) VALUES (?, ?, ?, ?, ?, ?)",
                    s.archiveId(), s.peerId(), s.direction(), s.startedAt(), s.bytesTransferred(), s.status());
            return new TransferSession(id, s.archiveId(), s.peerId(), s.direction(), s.startedAt(),
                    s.bytesTransferred(), s.status());
        }
        db.update("UPDATE transfer_sessions SET bytes_transferred = ?, status = ? WHERE id = ?",
                s.bytesTransferred(), s.status(), s.id());
        return s;
    }

    @Override
    public List<TransferSession> findByArchive(long archiveId) {
        return db.query("SELECT * FROM transfer_sessions WHERE archive_id = ? ORDER BY started_at DESC, id DESC",
                JdbcTransferSessionRepository::map, archiveId);
    }

    @Override
    public List<TransferSession> findRecent(int limit) {
        return db.query("SELECT * FROM transfer_sessions ORDER BY started_at DESC, id DESC LIMIT ?",
                JdbcTransferSessionRepository::map, limit);
    }

    private static TransferSession map(ResultSet rs) throws SQLException {
        return new TransferSession(rs.getLong("id"), rs.getLong("archive_id"), UUID.fromString(rs.getString("peer_id")),
                Direction.valueOf(rs.getString("direction")), Database.dateTime(rs, "started_at"),
                rs.getLong("bytes_transferred"), OperationStatus.valueOf(rs.getString("status")));
    }
}
