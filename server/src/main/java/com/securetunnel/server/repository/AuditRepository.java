package com.securetunnel.server.repository;

import com.securetunnel.server.model.AuditEntry;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class AuditRepository {

    private final JdbcTemplate jdbcTemplate;

    private final RowMapper<AuditEntry> auditRowMapper = (rs, rowNum) -> new AuditEntry(
            rs.getInt("id"),
            rs.getString("timestamp"),
            rs.getString("event_type"),
            rs.getString("username"),
            rs.getString("source_address"),
            rs.getString("destination"),
            rs.getString("details"),
            rs.getLong("bytes_sent"),
            rs.getLong("bytes_received")
    );

    public AuditRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void log(AuditEntry entry) {
        jdbcTemplate.update(
                "INSERT INTO audit_log (event_type, username, source_address, destination, details, bytes_sent, bytes_received) VALUES (?, ?, ?, ?, ?, ?, ?)",
                entry.getEventType(),
                entry.getUsername(),
                entry.getSourceAddress(),
                entry.getDestination(),
                entry.getDetails(),
                entry.getBytesSent(),
                entry.getBytesReceived()
        );
    }

    public List<AuditEntry> findAll(int limit) {
        return jdbcTemplate.query(
                "SELECT * FROM audit_log ORDER BY id DESC LIMIT ?",
                auditRowMapper,
                limit
        );
    }

    public List<AuditEntry> findByUsername(String username, int limit) {
        return jdbcTemplate.query(
                "SELECT * FROM audit_log WHERE username = ? ORDER BY id DESC LIMIT ?",
                auditRowMapper,
                username,
                limit
        );
    }

    public List<AuditEntry> findByEventType(String eventType, int limit) {
        return jdbcTemplate.query(
                "SELECT * FROM audit_log WHERE event_type = ? ORDER BY id DESC LIMIT ?",
                auditRowMapper,
                eventType,
                limit
        );
    }

    public List<AuditEntry> exportAll() {
        return jdbcTemplate.query("SELECT * FROM audit_log ORDER BY id ASC", auditRowMapper);
    }
}
