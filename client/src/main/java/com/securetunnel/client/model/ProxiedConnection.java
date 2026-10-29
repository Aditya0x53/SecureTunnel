package com.securetunnel.client.model;

import java.util.concurrent.atomic.AtomicLong;

public class ProxiedConnection {
    private final int streamId;
    private final String destination;
    private final String protocol; // SOCKS5, HTTPS, or HTTP
    private final long startedAt;
    private final AtomicLong bytesSent;
    private final AtomicLong bytesReceived;
    private volatile String status;

    public ProxiedConnection(int streamId, String destination, String protocol) {
        this.streamId = streamId;
        this.destination = destination;
        this.protocol = protocol;
        this.startedAt = System.currentTimeMillis();
        this.bytesSent = new AtomicLong(0);
        this.bytesReceived = new AtomicLong(0);
        this.status = "CONNECTED";
    }

    public int getStreamId() { return streamId; }
    public String getDestination() { return destination; }
    public String getProtocol() { return protocol; }
    public long getDurationSeconds() { return (System.currentTimeMillis() - startedAt) / 1000L; }
    public long getBytesSent() { return bytesSent.get(); }
    public long getBytesReceived() { return bytesReceived.get(); }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public void addBytesSent(long n) { bytesSent.addAndGet(n); }
    public void addBytesReceived(long n) { bytesReceived.addAndGet(n); }
}
