package dev.kplanky.othello.ws;

import dev.kplanky.othello.game.DisconnectPolicyService;
import dev.kplanky.othello.matchmaking.MatchmakingService;
import java.security.Principal;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * Notify the disconnect policy only when the first session opens or the last one closes. Closing
 * one of several tabs must leave the player online.
 */
@Component
public class PresenceEventListener {

    private final PresenceRegistry presence;
    private final DisconnectPolicyService policy;
    private final MatchmakingService matchmaking;

    public PresenceEventListener(
            PresenceRegistry presence, DisconnectPolicyService policy, MatchmakingService matchmaking) {
        this.presence = presence;
        this.policy = policy;
        this.matchmaking = matchmaking;
    }

    @EventListener
    public void onConnected(SessionConnectedEvent event) {
        UUID userId = userId(event.getUser());
        String sessionId = StompHeaderAccessor.wrap(event.getMessage()).getSessionId();
        if (userId != null && sessionId != null && presence.connect(userId, sessionId)) {
            policy.onUserOnline(userId);
        }
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        UUID userId = userId(event.getUser());
        String sessionId = event.getSessionId();
        if (userId != null && sessionId != null && presence.disconnect(userId, sessionId)) {
            // Closing a tab can bypass the lobby's HTTP cancellation.
            matchmaking.leave(userId);
            policy.onUserOffline(userId);
        }
    }

    private static UUID userId(Principal user) {
        return user instanceof StompPrincipal principal ? principal.userId() : null;
    }
}
