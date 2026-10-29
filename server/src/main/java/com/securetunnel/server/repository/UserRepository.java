package com.securetunnel.server.repository;

import com.securetunnel.server.model.User;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class UserRepository {

    private final JdbcTemplate jdbcTemplate;

    private final RowMapper<User> userRowMapper = (rs, rowNum) -> new User(
            rs.getInt("id"),
            rs.getString("username"),
            rs.getString("password_hash"),
            rs.getInt("enabled") == 1,
            rs.getInt("max_connections"),
            rs.getLong("bandwidth_limit_bps"),
            rs.getString("created_at"),
            rs.getString("updated_at")
    );

    public UserRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<User> findByUsername(String username) {
        try {
            User user = jdbcTemplate.queryForObject(
                    "SELECT * FROM users WHERE username = ?",
                    userRowMapper,
                    username
            );
            return Optional.ofNullable(user);
        } catch (EmptyResultDataAccessException e) {
            return Optional.empty();
        }
    }

    public List<User> findAll() {
        return jdbcTemplate.query("SELECT * FROM users ORDER BY username ASC", userRowMapper);
    }

    public void save(User user) {
        Optional<User> existing = findByUsername(user.getUsername());
        if (existing.isPresent()) {
            jdbcTemplate.update(
                    "UPDATE users SET password_hash = ?, enabled = ?, max_connections = ?, bandwidth_limit_bps = ?, updated_at = datetime('now') WHERE username = ?",
                    user.getPasswordHash(),
                    user.isEnabled() ? 1 : 0,
                    user.getMaxConnections(),
                    user.getBandwidthLimitBps(),
                    user.getUsername()
            );
        } else {
            jdbcTemplate.update(
                    "INSERT INTO users (username, password_hash, enabled, max_connections, bandwidth_limit_bps) VALUES (?, ?, ?, ?, ?)",
                    user.getUsername(),
                    user.getPasswordHash(),
                    user.isEnabled() ? 1 : 0,
                    user.getMaxConnections(),
                    user.getBandwidthLimitBps()
            );
        }
    }

    public void delete(String username) {
        jdbcTemplate.update("DELETE FROM users WHERE username = ?", username);
    }

    public void updatePassword(String username, String passwordHash) {
        jdbcTemplate.update("UPDATE users SET password_hash = ?, updated_at = datetime('now') WHERE username = ?", passwordHash, username);
    }

    public void setEnabled(String username, boolean enabled) {
        jdbcTemplate.update("UPDATE users SET enabled = ?, updated_at = datetime('now') WHERE username = ?", enabled ? 1 : 0, username);
    }
}
