package com.securetunnel.server.model;

public class User {
    private int id;
    private String username;
    private String passwordHash;
    private boolean enabled;
    private int maxConnections;
    private long bandwidthLimitBps;
    private String createdAt;
    private String updatedAt;

    public User() {}

    public User(int id, String username, String passwordHash, boolean enabled, int maxConnections, long bandwidthLimitBps, String createdAt, String updatedAt) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.enabled = enabled;
        this.maxConnections = maxConnections;
        this.bandwidthLimitBps = bandwidthLimitBps;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public int getMaxConnections() { return maxConnections; }
    public void setMaxConnections(int maxConnections) { this.maxConnections = maxConnections; }

    public long getBandwidthLimitBps() { return bandwidthLimitBps; }
    public void setBandwidthLimitBps(long bandwidthLimitBps) { this.bandwidthLimitBps = bandwidthLimitBps; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }

    public String getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(String updatedAt) { this.updatedAt = updatedAt; }
}
