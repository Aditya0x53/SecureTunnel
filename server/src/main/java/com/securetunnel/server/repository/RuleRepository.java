package com.securetunnel.server.repository;

import com.securetunnel.server.model.AccessRule;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class RuleRepository {

    private final JdbcTemplate jdbcTemplate;

    private final RowMapper<AccessRule> ruleRowMapper = (rs, rowNum) -> new AccessRule(
            rs.getInt("id"),
            rs.getString("username"),
            rs.getInt("priority"),
            rs.getString("action"),
            rs.getString("host_pattern"),
            rs.getInt("port_start"),
            rs.getInt("port_end"),
            rs.getString("created_at")
    );

    public RuleRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<AccessRule> findByUsername(String username) {
        return jdbcTemplate.query(
                "SELECT * FROM access_rules WHERE username = ? OR username = '*' ORDER BY priority ASC",
                ruleRowMapper,
                username
        );
    }

    public List<AccessRule> findAll() {
        return jdbcTemplate.query(
                "SELECT * FROM access_rules ORDER BY username ASC, priority ASC",
                ruleRowMapper
        );
    }

    public void save(AccessRule rule) {
        jdbcTemplate.update(
                "INSERT INTO access_rules (username, priority, action, host_pattern, port_start, port_end) VALUES (?, ?, ?, ?, ?, ?)",
                rule.getUsername(),
                rule.getPriority(),
                rule.getAction(),
                rule.getHostPattern(),
                rule.getPortStart(),
                rule.getPortEnd()
        );
    }

    public void update(AccessRule rule) {
        jdbcTemplate.update(
                "UPDATE access_rules SET username = ?, priority = ?, action = ?, host_pattern = ?, port_start = ?, port_end = ? WHERE id = ?",
                rule.getUsername(),
                rule.getPriority(),
                rule.getAction(),
                rule.getHostPattern(),
                rule.getPortStart(),
                rule.getPortEnd(),
                rule.getId()
        );
    }

    public void delete(int id) {
        jdbcTemplate.update("DELETE FROM access_rules WHERE id = ?", id);
    }
}
