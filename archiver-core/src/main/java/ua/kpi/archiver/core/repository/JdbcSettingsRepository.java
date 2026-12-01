package ua.kpi.archiver.core.repository;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public class JdbcSettingsRepository implements SettingsRepository {

    private final Database db;

    public JdbcSettingsRepository(Database db) {
        this.db = db;
    }

    @Override
    public Optional<String> get(String key) {
        return db.queryOne("SELECT value FROM settings WHERE key = ?", rs -> rs.getString(1), key);
    }

    @Override
    public void put(String key, String value) {
        if (value == null) {
            db.update("DELETE FROM settings WHERE key = ?", key);
        } else {
            db.update("INSERT INTO settings (key, value) VALUES (?, ?) ON CONFLICT (key) DO UPDATE SET value = excluded.value",
                    key, value);
        }
    }

    @Override
    public Map<String, String> getAll() {
        Map<String, String> result = new LinkedHashMap<>();
        db.query("SELECT key, value FROM settings ORDER BY key", rs -> result.put(rs.getString(1), rs.getString(2)));
        return result;
    }
}
