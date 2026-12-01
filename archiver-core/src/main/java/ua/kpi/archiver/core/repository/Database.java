package ua.kpi.archiver.core.repository;

import org.flywaydb.core.Flyway;
import org.sqlite.SQLiteConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Локальна база SQLite вузла: підключення, міграції Flyway і допоміжні методи JDBC для репозиторіїв.
 * Кожна операція відкриває власне з'єднання з увімкненими зовнішніми ключами, тому базою безпечно
 * користуватися з фонових потоків UI і мережевого модуля.
 */
public class Database {

    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet rs) throws SQLException;
    }

    private final String url;
    private final SQLiteConfig config;

    public Database(Path file) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("Не вдалося створити папку для бази даних", e);
        }
        this.url = "jdbc:sqlite:" + file.toAbsolutePath();
        this.config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(5000);
        config.setJournalMode(SQLiteConfig.JournalMode.WAL);
    }

    /** Відкриває базу і застосовує міграції {@code db/migration}. */
    public static Database open(Path file) {
        Database db = new Database(file);
        db.migrate();
        return db;
    }

    /** Стандартне розташування: {@code %APPDATA%\Archiver\archiver.db} або {@code ~/.archiver/archiver.db}. */
    public static Path defaultLocation() {
        String appData = System.getenv("APPDATA");
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        if (windows && appData != null) {
            return Paths.get(appData, "Archiver", "archiver.db");
        }
        return Paths.get(System.getProperty("user.home"), ".archiver", "archiver.db");
    }

    public void migrate() {
        Flyway.configure()
                .dataSource(url, null, null)
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    public Connection connect() throws SQLException {
        return config.createConnection(url);
    }

    public <T> List<T> query(String sql, RowMapper<T> mapper, Object... params) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                List<T> result = new ArrayList<>();
                while (rs.next()) {
                    result.add(mapper.map(rs));
                }
                return result;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Помилка читання з бази даних: " + e.getMessage(), e);
        }
    }

    public <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... params) {
        List<T> list = query(sql, mapper, params);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.getFirst());
    }

    /** @return кількість змінених рядків */
    public int update(String sql, Object... params) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            return ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Помилка запису в базу даних: " + e.getMessage(), e);
        }
    }

    /** @return згенерований первинний ключ */
    public long insert(String sql, Object... params) {
        try (Connection c = connect(); PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, params);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("База не повернула ключ нового рядка");
                }
                return keys.getLong(1);
            }
        } catch (SQLException e) {
            throw new DataAccessException("Помилка запису в базу даних: " + e.getMessage(), e);
        }
    }

    /** Перетворює значення Java у типи SQLite: дати й шляхи — текст, логічні — 0/1, переліки — ім'я. */
    private static void bind(PreparedStatement ps, Object[] params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            Object value = switch (p) {
                case null -> null;
                case LocalDateTime t -> t.toString();
                case Path path -> path.toString();
                case Enum<?> e -> e.name();
                case Boolean b -> b ? 1 : 0;
                case UUID u -> u.toString();
                default -> p;
            };
            ps.setObject(i + 1, value);
        }
    }

    // Читання значень із ResultSet з тими самими перетвореннями.

    public static LocalDateTime dateTime(ResultSet rs, String column) throws SQLException {
        String s = rs.getString(column);
        return s == null ? null : LocalDateTime.parse(s);
    }

    public static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long v = rs.getLong(column);
        return rs.wasNull() ? null : v;
    }

    public static Boolean nullableBoolean(ResultSet rs, String column) throws SQLException {
        int v = rs.getInt(column);
        return rs.wasNull() ? null : v != 0;
    }
}
