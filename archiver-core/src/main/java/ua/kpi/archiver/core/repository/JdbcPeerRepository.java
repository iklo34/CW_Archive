package ua.kpi.archiver.core.repository;

import ua.kpi.archiver.core.model.Peer;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class JdbcPeerRepository implements PeerRepository {

    private final Database db;

    public JdbcPeerRepository(Database db) {
        this.db = db;
    }

    @Override
    public void save(Peer p) {
        db.update("""
                INSERT INTO peers (peer_id, name, ip_address, port, last_seen, is_online) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (peer_id) DO UPDATE SET name = excluded.name, ip_address = excluded.ip_address,
                    port = excluded.port, last_seen = excluded.last_seen, is_online = excluded.is_online
                """, p.peerId(), p.name(), p.ipAddress(), p.port(), p.lastSeen(), p.online());
    }

    @Override
    public Optional<Peer> findById(UUID peerId) {
        return db.queryOne("SELECT * FROM peers WHERE peer_id = ?", JdbcPeerRepository::map, peerId);
    }

    @Override
    public List<Peer> findAll() {
        return db.query("SELECT * FROM peers ORDER BY is_online DESC, name", JdbcPeerRepository::map);
    }

    @Override
    public int markOfflineSeenBefore(LocalDateTime threshold) {
        return db.update("UPDATE peers SET is_online = 0 WHERE is_online = 1 AND last_seen < ?", threshold);
    }

    private static Peer map(ResultSet rs) throws SQLException {
        return new Peer(UUID.fromString(rs.getString("peer_id")), rs.getString("name"), rs.getString("ip_address"),
                rs.getInt("port"), Database.dateTime(rs, "last_seen"), rs.getInt("is_online") != 0);
    }
}
