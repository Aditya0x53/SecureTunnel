package com.securetunnel.server.service;

import com.securetunnel.server.model.ConnectionInfo;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class SessionRegistry {

    private final ConcurrentHashMap<Integer, ConnectionInfo> activeStreams = new ConcurrentHashMap<>();

    public void register(ConnectionInfo info) {
        activeStreams.put(info.getStreamId(), info);
    }

    public ConnectionInfo remove(int streamId) {
        return activeStreams.remove(streamId);
    }

    public ConnectionInfo get(int streamId) {
        return activeStreams.get(streamId);
    }

    public Collection<ConnectionInfo> getAll() {
        return activeStreams.values();
    }

    public List<ConnectionInfo> getByUsername(String username) {
        return activeStreams.values().stream()
                .filter(c -> c.getUsername().equalsIgnoreCase(username))
                .collect(Collectors.toList());
    }

    public int getOnlineUserCount() {
        return (int) activeStreams.values().stream()
                .map(ConnectionInfo::getUsername)
                .distinct()
                .count();
    }

    public int getActiveConnectionCount() {
        return activeStreams.size();
    }

    public int getUserConnectionCount(String username) {
        return (int) activeStreams.values().stream()
                .filter(c -> c.getUsername().equalsIgnoreCase(username))
                .count();
    }
}
