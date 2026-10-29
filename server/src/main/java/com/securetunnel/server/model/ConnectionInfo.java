package com.securetunnel.server.model;

import java.util.concurrent.atomic.AtomicLong;

public class ConnectionInfo {
    private final int streamId;
    private final String username;
    private final String sourceAddress;
    private final String destinationHost;
    private final int destinationPort;
    private final long connectedAtMillis;
    private final AtomicLong bytesSent;
    private final AtomicLong bytesReceived;
    private volatile String status;

    public ConnectionInfo(int streamId, String username, String sourceAddress, String destinationHost, int destinationPort) {
        this.streamId = streamId;
        this.username = username;
        this.sourceAddress = sourceAddress;
        this.destinationHost = destinationHost;
        this.destinationPort = destinationPort;
        this.connectedAtMillis = System.currentTimeMillis();
        this.bytesSent = new AtomicLong(0);
        this.bytesReceived = new AtomicLong(0);
        this.status = "ACTIVE";
    }

    public int getStreamId() { return streamId; }
    public String getUsername() { return username; }
    public String getSourceAddress() { return sourceAddress; }
    public String getDestinationHost() { return destinationHost; }
    public int getDestinationPort() { return destinationPort; }
    public String getDestination() { return destinationHost + ":" + destinationPort; }
    public long getConnectedAtMillis() { return connectedAtMillis; }
    
    public long getBytesSent() { return bytesSent.get(); }
    public long getBytesReceived() { return bytesReceived.get(); }
    
    public void addBytesSent(long n) { bytesSent.addAndGet(n); }
    public void addBytesReceived(long n) { bytesReceived.addAndGet(n); }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public long getDurationSeconds() {
        return (System.currentTimeMillis() - connectedAtMillis) / 1000L;
    }
}
