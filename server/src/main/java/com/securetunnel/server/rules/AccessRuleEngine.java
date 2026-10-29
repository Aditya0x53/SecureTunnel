package com.securetunnel.server.rules;

import com.securetunnel.server.model.AccessRule;
import com.securetunnel.server.repository.RuleRepository;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class AccessRuleEngine {

    private final RuleRepository ruleRepository;

    public AccessRuleEngine(RuleRepository ruleRepository) {
        this.ruleRepository = ruleRepository;
    }

    /**
     * Evaluates access rules for a user requesting to connect to host:port.
     * Rules are evaluated in priority order (lowest priority number first).
     * First matching rule wins.
     * If no rules match, access is ALLOWED by default.
     */
    public boolean isAllowed(String username, String host, int port) {
        List<AccessRule> rules = ruleRepository.findByUsername(username);
        if (rules.isEmpty()) {
            return true;
        }

        for (AccessRule rule : rules) {
            if (matches(rule, host, port)) {
                return "ALLOW".equalsIgnoreCase(rule.getAction());
            }
        }

        return true;
    }

    private boolean matches(AccessRule rule, String host, int port) {
        // Port check
        if (port < rule.getPortStart() || port > rule.getPortEnd()) {
            return false;
        }

        // Host pattern check
        String pattern = rule.getHostPattern();
        if (pattern == null || pattern.isEmpty() || "*".equals(pattern)) {
            return true;
        }

        if (pattern.startsWith("*.")) {
            String suffix = pattern.substring(2);
            return host.equalsIgnoreCase(suffix) || host.toLowerCase().endsWith("." + suffix.toLowerCase());
        }

        if (pattern.endsWith("*")) {
            String prefix = pattern.substring(0, pattern.length() - 1);
            return host.toLowerCase().startsWith(prefix.toLowerCase());
        }

        return host.equalsIgnoreCase(pattern);
    }
}
