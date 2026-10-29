package com.securetunnel.server.config;

import com.securetunnel.shared.PasswordUtil;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration
public class DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(DatabaseConfig.class);

    private final JdbcTemplate jdbcTemplate;

    public DatabaseConfig(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostConstruct
    public void initializeDatabase() {
        try {
            // Enable WAL mode for SQLite
            jdbcTemplate.execute("PRAGMA journal_mode=WAL;");
            jdbcTemplate.execute("PRAGMA synchronous=NORMAL;");

            // Update default admin password if it has not been set yet
            Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username = 'admin' AND (password_hash IS NULL OR password_hash = '')",
                Integer.class
            );
            if (count != null && count > 0) {
                String adminHash = PasswordUtil.hashPassword("admin");
                jdbcTemplate.update("UPDATE users SET password_hash = ? WHERE username = 'admin'", adminHash);
                log.info("Initialized default 'admin' user with hashed password (admin).");
            }
        } catch (Exception e) {
            log.error("Failed to initialize database PRAGMA or admin user", e);
        }
    }
}
