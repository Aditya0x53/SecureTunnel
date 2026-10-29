package com.securetunnel.server.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

@Primary
@Component
@ConfigurationProperties(prefix = "securetunnel.server")
public class ServerProperties {
    private int port = 8443;
    private String keystorePath = "server.p12";
    private String keystorePassword = "changeit";
    private int maxConnections = 1000;
    private long globalBandwidthLimitBps = 0;
    private int lockoutThreshold = 5;
    private int lockoutDurationMinutes = 15;

    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }

    public String getKeystorePath() { return keystorePath; }
    public void setKeystorePath(String keystorePath) { this.keystorePath = keystorePath; }

    public String getKeystorePassword() { return keystorePassword; }
    public void setKeystorePassword(String keystorePassword) { this.keystorePassword = keystorePassword; }

    public int getMaxConnections() { return maxConnections; }
    public void setMaxConnections(int maxConnections) { this.maxConnections = maxConnections; }

    public long getGlobalBandwidthLimitBps() { return globalBandwidthLimitBps; }
    public void setGlobalBandwidthLimitBps(long globalBandwidthLimitBps) { this.globalBandwidthLimitBps = globalBandwidthLimitBps; }

    public int getLockoutThreshold() { return lockoutThreshold; }
    public void setLockoutThreshold(int lockoutThreshold) { this.lockoutThreshold = lockoutThreshold; }

    public int getLockoutDurationMinutes() { return lockoutDurationMinutes; }
    public void setLockoutDurationMinutes(int lockoutDurationMinutes) { this.lockoutDurationMinutes = lockoutDurationMinutes; }
}
