package com.securetunnel.server.model;

public class AccessRule {
    private int id;
    private String username;
    private int priority;
    private String action; // ALLOW or DENY
    private String hostPattern;
    private int portStart;
    private int portEnd;
    private String createdAt;

    public AccessRule() {}

    public AccessRule(int id, String username, int priority, String action, String hostPattern, int portStart, int portEnd, String createdAt) {
        this.id = id;
        this.username = username;
        this.priority = priority;
        this.action = action;
        this.hostPattern = hostPattern;
        this.portStart = portStart;
        this.portEnd = portEnd;
        this.createdAt = createdAt;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getHostPattern() { return hostPattern; }
    public void setHostPattern(String hostPattern) { this.hostPattern = hostPattern; }

    public int getPortStart() { return portStart; }
    public void setPortStart(int portStart) { this.portStart = portStart; }

    public int getPortEnd() { return portEnd; }
    public void setPortEnd(int portEnd) { this.portEnd = portEnd; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }

    public String getPortRange() {
        return portStart + "-" + portEnd;
    }
}
