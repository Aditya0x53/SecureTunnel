package com.securetunnel.server.model;

public class AuditEntry {
    private int id;
    private String timestamp;
    private String eventType;
    private String username;
    private String sourceAddress;
    private String destination;
    private String details;
    private long bytesSent;
    private long bytesReceived;

    public AuditEntry() {}

    public AuditEntry(int id, String timestamp, String eventType, String username, String sourceAddress, String destination, String details, long bytesSent, long bytesReceived) {
        this.id = id;
        this.timestamp = timestamp;
        this.eventType = eventType;
        this.username = username;
        this.sourceAddress = sourceAddress;
        this.destination = destination;
        this.details = details;
        this.bytesSent = bytesSent;
        this.bytesReceived = bytesReceived;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getTimestamp() { return timestamp; }
    public void setTimestamp(String timestamp) { this.timestamp = timestamp; }

    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getSourceAddress() { return sourceAddress; }
    public void setSourceAddress(String sourceAddress) { this.sourceAddress = sourceAddress; }

    public String getDestination() { return destination; }
    public void setDestination(String destination) { this.destination = destination; }

    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details; }

    public long getBytesSent() { return bytesSent; }
    public void setBytesSent(long bytesSent) { this.bytesSent = bytesSent; }

    public long getBytesReceived() { return bytesReceived; }
    public void setBytesReceived(long bytesReceived) { this.bytesReceived = bytesReceived; }
}
