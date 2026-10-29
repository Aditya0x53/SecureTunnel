package com.securetunnel.server.service;

import com.securetunnel.server.model.AuditEntry;
import com.securetunnel.server.model.User;
import com.securetunnel.server.repository.AuditRepository;
import com.securetunnel.server.repository.UserRepository;
import com.securetunnel.shared.PasswordUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class AuthenticationService {

    private static final Logger log = LoggerFactory.getLogger(AuthenticationService.class);

    private final UserRepository userRepository;
    private final AccountLockoutService lockoutService;
    private final AuditRepository auditRepository;
    private final ApplicationEventPublisher eventPublisher;

    public AuthenticationService(UserRepository userRepository,
                                 AccountLockoutService lockoutService,
                                 AuditRepository auditRepository,
                                 ApplicationEventPublisher eventPublisher) {
        this.userRepository = userRepository;
        this.lockoutService = lockoutService;
        this.auditRepository = auditRepository;
        this.eventPublisher = eventPublisher;
    }

    public boolean authenticate(String username, String password, String sourceAddress) {
        if (lockoutService.isLocked(username)) {
            log.warn("Login attempt for locked account: {} from {}", username, sourceAddress);
            auditRepository.log(new AuditEntry(0, null, "LOGIN_LOCKED", username, sourceAddress, "-", "Account is locked due to excessive failed attempts", 0, 0));
            return false;
        }

        Optional<User> userOpt = userRepository.findByUsername(username);
        if (userOpt.isEmpty()) {
            log.warn("Login attempt for non-existent user: {} from {}", username, sourceAddress);
            lockoutService.recordFailure(username);
            auditRepository.log(new AuditEntry(0, null, "LOGIN_FAILED", username, sourceAddress, "-", "User not found", 0, 0));
            return false;
        }

        User user = userOpt.get();
        if (!user.isEnabled()) {
            log.warn("Login attempt for disabled user: {} from {}", username, sourceAddress);
            auditRepository.log(new AuditEntry(0, null, "LOGIN_DISABLED", username, sourceAddress, "-", "Account is disabled", 0, 0));
            return false;
        }

        boolean verified = PasswordUtil.verifyPassword(password, user.getPasswordHash());
        if (!verified) {
            log.warn("Invalid password for user: {} from {}", username, sourceAddress);
            lockoutService.recordFailure(username);
            auditRepository.log(new AuditEntry(0, null, "LOGIN_FAILED", username, sourceAddress, "-", "Invalid password", 0, 0));
            return false;
        }

        // Successful authentication
        lockoutService.resetFailures(username);
        log.info("User authenticated successfully: {} from {}", username, sourceAddress);
        auditRepository.log(new AuditEntry(0, null, "LOGIN_SUCCESS", username, sourceAddress, "-", "Successful authentication", 0, 0));
        return true;
    }
}
