-- Enable WAL mode for concurrent reads
PRAGMA journal_mode=WAL;

CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL,
    enabled INTEGER NOT NULL DEFAULT 1,
    max_connections INTEGER NOT NULL DEFAULT 10,
    bandwidth_limit_bps INTEGER NOT NULL DEFAULT 0,  -- 0 = unlimited
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    updated_at TEXT NOT NULL DEFAULT (datetime('now'))
);

CREATE TABLE IF NOT EXISTS access_rules (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    username TEXT NOT NULL,
    priority INTEGER NOT NULL DEFAULT 0,
    action TEXT NOT NULL DEFAULT 'DENY',  -- ALLOW or DENY
    host_pattern TEXT NOT NULL DEFAULT '*',
    port_start INTEGER NOT NULL DEFAULT 0,
    port_end INTEGER NOT NULL DEFAULT 65535,
    created_at TEXT NOT NULL DEFAULT (datetime('now')),
    FOREIGN KEY (username) REFERENCES users(username) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS audit_log (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    timestamp TEXT NOT NULL DEFAULT (datetime('now')),
    event_type TEXT NOT NULL,
    username TEXT,
    source_address TEXT,
    destination TEXT,
    details TEXT,
    bytes_sent INTEGER DEFAULT 0,
    bytes_received INTEGER DEFAULT 0
);

CREATE TABLE IF NOT EXISTS connection_log (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    stream_id INTEGER NOT NULL,
    username TEXT NOT NULL,
    source_address TEXT,
    destination_host TEXT,
    destination_port INTEGER,
    connected_at TEXT NOT NULL DEFAULT (datetime('now')),
    disconnected_at TEXT,
    bytes_sent INTEGER DEFAULT 0,
    bytes_received INTEGER DEFAULT 0,
    status TEXT DEFAULT 'ACTIVE'
);

-- Insert default admin user if not exists
INSERT OR IGNORE INTO users (username, password_hash, enabled, max_connections, bandwidth_limit_bps)
VALUES ('admin', '', 1, 100, 0);
