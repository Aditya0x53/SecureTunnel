package com.securetunnel.server.service;

import com.securetunnel.server.config.ServerProperties;
import com.securetunnel.server.model.User;
import com.securetunnel.server.repository.UserRepository;
import com.securetunnel.shared.TokenBucketRateLimiter;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class BandwidthAccountingService {

    private final ServerProperties properties;
    private final UserRepository userRepository;

    private final AtomicLong totalBytesSent = new AtomicLong(0);
    private final AtomicLong totalBytesReceived = new AtomicLong(0);

    private final ConcurrentHashMap<String, AtomicLong> userBytesSent = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicLong> userBytesReceived = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, TokenBucketRateLimiter> userLimiters = new ConcurrentHashMap<>();
    private volatile TokenBucketRateLimiter globalLimiter;

    public BandwidthAccountingService(ServerProperties properties, UserRepository userRepository) {
        this.properties = properties;
        this.userRepository = userRepository;
        initGlobalLimiter();
    }

    private void initGlobalLimiter() {
        long globalBps = properties.getGlobalBandwidthLimitBps();
        if (globalBps > 0) {
            this.globalLimiter = new TokenBucketRateLimiter(globalBps * 2, globalBps);
        }
    }

    public void recordBytesSent(String username, long bytes) {
        totalBytesSent.addAndGet(bytes);
        if (username != null) {
            userBytesSent.computeIfAbsent(username, u -> new AtomicLong(0)).addAndGet(bytes);
        }
    }

    public void recordBytesReceived(String username, long bytes) {
        totalBytesReceived.addAndGet(bytes);
        if (username != null) {
            userBytesReceived.computeIfAbsent(username, u -> new AtomicLong(0)).addAndGet(bytes);
        }
    }

    public boolean checkRateLimit(String username, long bytes) {
        if (globalLimiter != null && !globalLimiter.tryConsume(bytes)) {
            return false;
        }

        if (username != null) {
            TokenBucketRateLimiter limiter = userLimiters.computeIfAbsent(username, u -> {
                Optional<User> userOpt = userRepository.findByUsername(u);
                long limitBps = userOpt.map(User::getBandwidthLimitBps).orElse(0L);
                if (limitBps > 0) {
                    return new TokenBucketRateLimiter(limitBps * 2, limitBps);
                }
                return null;
            });

            if (limiter != null && !limiter.tryConsume(bytes)) {
                return false;
            }
        }

        return true;
    }

    public long getTotalBytesSent() { return totalBytesSent.get(); }
    public long getTotalBytesReceived() { return totalBytesReceived.get(); }

    public void setUserLimit(String username, long limitBps) {
        if (limitBps > 0) {
            userLimiters.put(username, new TokenBucketRateLimiter(limitBps * 2, limitBps));
        } else {
            userLimiters.remove(username);
        }
    }
}
