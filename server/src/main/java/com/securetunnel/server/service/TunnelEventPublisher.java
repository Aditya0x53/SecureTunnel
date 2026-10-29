package com.securetunnel.server.service;

import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

@Service
public class TunnelEventPublisher {

    private final ApplicationEventPublisher eventPublisher;

    public TunnelEventPublisher(ApplicationEventPublisher eventPublisher) {
        this.eventPublisher = eventPublisher;
    }

    public static class TunnelEvent extends ApplicationEvent {
        private final String type;
        private final String username;
        private final String details;

        public TunnelEvent(Object source, String type, String username, String details) {
            super(source);
            this.type = type;
            this.username = username;
            this.details = details;
        }

        public String getType() { return type; }
        public String getUsername() { return username; }
        public String getDetails() { return details; }
    }

    public void publish(String type, String username, String details) {
        eventPublisher.publishEvent(new TunnelEvent(this, type, username, details));
    }
}
