package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.TestResult;
import ua.kpi.archiver.core.model.TestStatus;

import java.util.List;

public class JdbcTestResultRepository implements TestResultRepository {

    private final Database db;

    public JdbcTestResultRepository(Database db) {
        this.db = db;
    }

    @Override
    public TestResult save(TestResult r) {
        long id = db.insert("INSERT INTO test_results (archive_id, tested_at, status, damaged_entries, message) VALUES (?, ?, ?, ?, ?)",
                r.archiveId(), r.testedAt(), r.status(), r.damagedEntries(), r.message());
        return new TestResult(id, r.archiveId(), r.testedAt(), r.status(), r.damagedEntries(), r.message());
    }

    @Override
    public List<TestResult> findByArchive(long archiveId) {
        return db.query("SELECT * FROM test_results WHERE archive_id = ? ORDER BY tested_at DESC, id DESC",
                rs -> new TestResult(rs.getLong("id"), rs.getLong("archive_id"), Database.dateTime(rs, "tested_at"),
                        TestStatus.valueOf(rs.getString("status")), rs.getInt("damaged_entries"), rs.getString("message")),
                archiveId);
    }
}
