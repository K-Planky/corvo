package dev.kplanky.othello.ws;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Tracks each user's active STOMP session IDs in memory. Duplicate disconnect events are harmless.
 * Presence is local to this server instance.
 */
@Component
public class PresenceRegistry {

    private final ConcurrentHashMap<UUID, Set<String>> sessionsByUser = new ConcurrentHashMap<>();

    /** Returns true when the user's first session opens. */
    public boolean connect(UUID userId, String sessionId) {
        boolean[] cameOnline = {false};
        sessionsByUser.compute(userId, (id, sessions) -> {
            if (sessions == null) {
                sessions = ConcurrentHashMap.newKeySet();
                cameOnline[0] = true;
            }
            sessions.add(sessionId);
            return sessions;
        });
        return cameOnline[0];
    }

    /** Returns true when the user's last session closes. */
    public boolean disconnect(UUID userId, String sessionId) {
        boolean[] wentOffline = {false};
        sessionsByUser.compute(userId, (id, sessions) -> {
            if (sessions == null) {
                return null;
            }
            sessions.remove(sessionId);
            if (sessions.isEmpty()) {
                wentOffline[0] = true;
                return null; // drop the empty set so the map doesn't leak keys
            }
            return sessions;
        });
        return wentOffline[0];
    }

    /** Whether {@code userId} currently holds at least one live STOMP session. */
    public boolean isOnline(UUID userId) {
        return sessionsByUser.containsKey(userId);
    }
}
