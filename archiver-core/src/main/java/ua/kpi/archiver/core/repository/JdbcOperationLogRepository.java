package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.OperationLog;
import ua.kpi.archiver.core.model.OperationStatus;
import ua.kpi.archiver.core.model.OperationType;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class JdbcOperationLogRepository implements OperationLogRepository {

    private final Database db;

    public JdbcOperationLogRepository(Database db) {
        this.db = db;
    }

    @Override
    public OperationLog save(OperationLog l) {
        if (l.id() == null) {
            long id = db.insert("INSERT INTO operation_logs (archive_id, type, started_at, finished_at, status, details) VALUES (?, ?, ?, ?, ?, ?)",
                    l.archiveId(), l.type(), l.startedAt(), l.finishedAt(), l.status(), l.details());
            return new OperationLog(id, l.archiveId(), l.type(), l.startedAt(), l.finishedAt(), l.status(), l.details());
        }
        db.update("UPDATE operation_logs SET archive_id = ?, finished_at = ?, status = ?, details = ? WHERE id = ?",
                l.archiveId(), l.finishedAt(), l.status(), l.details(), l.id());
        return l;
    }

    @Override
    public List<OperationLog> findRecent(int limit) {
        return db.query("SELECT * FROM operation_logs ORDER BY started_at DESC, id DESC LIMIT ?",
                JdbcOperationLogRepository::map, limit);
    }

    @Override
    public List<OperationLog> findByArchive(long archiveId) {
        return db.query("SELECT * FROM operation_logs WHERE archive_id = ? ORDER BY started_at DESC, id DESC",
                JdbcOperationLogRepository::map, archiveId);
    }

    private static OperationLog map(ResultSet rs) throws SQLException {
        return new OperationLog(rs.getLong("id"), Database.nullableLong(rs, "archive_id"),
                OperationType.valueOf(rs.getString("type")), Database.dateTime(rs, "started_at"),
                Database.dateTime(rs, "finished_at"), OperationStatus.valueOf(rs.getString("status")),
                rs.getString("details"));
    }
}
