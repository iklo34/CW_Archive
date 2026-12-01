package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.ChecksumAlgorithm;
import ua.kpi.archiver.core.model.ChecksumRecord;

import java.util.List;

public class JdbcChecksumRecordRepository implements ChecksumRecordRepository {

    private final Database db;

    public JdbcChecksumRecordRepository(Database db) {
        this.db = db;
    }

    @Override
    public ChecksumRecord save(ChecksumRecord r) {
        long id = db.insert("INSERT INTO checksum_records (archive_id, algorithm, value, calculated_at, is_valid) VALUES (?, ?, ?, ?, ?)",
                r.archiveId(), r.algorithm(), r.value(), r.calculatedAt(), r.valid());
        return new ChecksumRecord(id, r.archiveId(), r.algorithm(), r.value(), r.calculatedAt(), r.valid());
    }

    @Override
    public List<ChecksumRecord> findByArchive(long archiveId) {
        return db.query("SELECT * FROM checksum_records WHERE archive_id = ? ORDER BY calculated_at DESC, id DESC",
                rs -> new ChecksumRecord(rs.getLong("id"), rs.getLong("archive_id"),
                        ChecksumAlgorithm.valueOf(rs.getString("algorithm")), rs.getString("value"),
                        Database.dateTime(rs, "calculated_at"), Database.nullableBoolean(rs, "is_valid")),
                archiveId);
    }
}
