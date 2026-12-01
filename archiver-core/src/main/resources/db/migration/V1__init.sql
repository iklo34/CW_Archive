-- Початкова схема бази даних архіватора.
-- Записи архівів (ArchiveEntry) не зберігаються: вони читаються з файлу. У БД лише метадані.
-- Дати зберігаються як текст ISO-8601 (yyyy-MM-ddTHH:mm:ss), логічні значення — як 0/1.

CREATE TABLE archives (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    name              TEXT    NOT NULL,
    path              TEXT    NOT NULL UNIQUE,
    format            TEXT    NOT NULL CHECK (format IN ('ZIP', 'TAR_GZ', 'RAR', 'ACE')),
    size              INTEGER NOT NULL DEFAULT 0,
    compression_level INTEGER NOT NULL DEFAULT 0 CHECK (compression_level BETWEEN 0 AND 9),
    comment           TEXT,
    is_multi_volume   INTEGER NOT NULL DEFAULT 0,
    created_at        TEXT,
    modified_at       TEXT,
    last_opened_at    TEXT
);
CREATE INDEX idx_archives_last_opened ON archives (last_opened_at);

CREATE TABLE archive_volumes (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    archive_id INTEGER NOT NULL REFERENCES archives (id) ON DELETE CASCADE,
    number     INTEGER NOT NULL,
    path       TEXT    NOT NULL,
    size       INTEGER NOT NULL,
    checksum   TEXT    NOT NULL,
    UNIQUE (archive_id, number)
);

CREATE TABLE checksum_records (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    archive_id    INTEGER NOT NULL REFERENCES archives (id) ON DELETE CASCADE,
    algorithm     TEXT    NOT NULL CHECK (algorithm IN ('CRC32', 'MD5', 'SHA256')),
    value         TEXT    NOT NULL,
    calculated_at TEXT    NOT NULL,
    is_valid      INTEGER
);
CREATE INDEX idx_checksum_records_archive ON checksum_records (archive_id);

CREATE TABLE test_results (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    archive_id      INTEGER NOT NULL REFERENCES archives (id) ON DELETE CASCADE,
    tested_at       TEXT    NOT NULL,
    status          TEXT    NOT NULL CHECK (status IN ('OK', 'DAMAGED', 'ERROR')),
    damaged_entries INTEGER NOT NULL DEFAULT 0,
    message         TEXT
);
CREATE INDEX idx_test_results_archive ON test_results (archive_id);

CREATE TABLE operation_logs (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    archive_id  INTEGER REFERENCES archives (id) ON DELETE CASCADE,
    type        TEXT    NOT NULL,
    started_at  TEXT    NOT NULL,
    finished_at TEXT,
    status      TEXT    NOT NULL CHECK (status IN ('IN_PROGRESS', 'SUCCESS', 'FAILED', 'CANCELLED')),
    details     TEXT
);
CREATE INDEX idx_operation_logs_started ON operation_logs (started_at);

CREATE TABLE peers (
    peer_id    TEXT    PRIMARY KEY,
    name       TEXT    NOT NULL,
    ip_address TEXT    NOT NULL,
    port       INTEGER NOT NULL,
    last_seen  TEXT    NOT NULL,
    is_online  INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE shared_archives (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    archive_id INTEGER NOT NULL UNIQUE REFERENCES archives (id) ON DELETE CASCADE,
    shared_at  TEXT    NOT NULL,
    sha256     TEXT    NOT NULL,
    is_active  INTEGER NOT NULL DEFAULT 1
);

CREATE TABLE transfer_sessions (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    archive_id        INTEGER NOT NULL REFERENCES archives (id) ON DELETE CASCADE,
    peer_id           TEXT    NOT NULL REFERENCES peers (peer_id),
    direction         TEXT    NOT NULL CHECK (direction IN ('UPLOAD', 'DOWNLOAD')),
    started_at        TEXT    NOT NULL,
    bytes_transferred INTEGER NOT NULL DEFAULT 0,
    status            TEXT    NOT NULL CHECK (status IN ('IN_PROGRESS', 'SUCCESS', 'FAILED', 'CANCELLED'))
);
CREATE INDEX idx_transfer_sessions_archive ON transfer_sessions (archive_id);

CREATE TABLE settings (
    key   TEXT PRIMARY KEY,
    value TEXT
);
