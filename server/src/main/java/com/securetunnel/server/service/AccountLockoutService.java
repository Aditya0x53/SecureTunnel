package com.securetunnel.server.service;

import com.securetunnel.server.config.ServerProperties;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class AccountLockoutService {

    private final ServerProperties properties;
    private final ConcurrentHashMap<String, LockoutState> lockoutStates = new ConcurrentHashMap<>();

    public AccountLockoutService(ServerProperties properties) {
        this.properties = properties;
    }

    private static class LockoutState {
        final AtomicInteger failureCount = new AtomicInteger(0);
        volatile long lockoutUntilMillis = 0;
    }

    public boolean isLocked(String username) {
        LockoutState state = lockoutStates.get(username);
        if (state == null) return false;
        long now = System.currentTimeMillis();
        if (now < state.lockoutUntilMillis) {
            return true;
        }
        if (state.lockoutUntilMillis > 0 && now >= state.lockoutUntilMillis) {
            // Lockout period expired
            lockoutStates.remove(username);
            return false;
        }
        return false;
    }

    public void recordFailure(String username) {
        LockoutState state = lockoutStates.computeIfAbsent(username, u -> new LockoutState());
        int count = state.failureCount.incrementAndGet();
        if (count >= properties.getLockoutThreshold()) {
            state.lockoutUntilMillis = System.currentTimeMillis() + (properties.getLockoutDurationMinutes() * 60_000L);
        }
    }

    public void resetFailures(String username) {
        lockoutStates.remove(username);
    }
}
