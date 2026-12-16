package dev.kplanky.othello.ws;

import dev.kplanky.othello.auth.JwtService;
import dev.kplanky.othello.auth.JwtService.JwtPrincipal;
import dev.kplanky.othello.repository.GameRepository;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/**
 * Verifies the bearer token on STOMP {@code CONNECT} and binds a {@link StompPrincipal} to the
 * session. Subscriptions to a game topic require a seat in that game. Throwing from {@code preSend}
 * rejects the frame before the broker processes it.
 */
@Component
public class StompAuthChannelInterceptor implements ChannelInterceptor {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String GAME_TOPIC_PREFIX = "/topic/games/";

    private final JwtService jwtService;
    private final GameRepository games;

    public StompAuthChannelInterceptor(JwtService jwtService, GameRepository games) {
        this.jwtService = jwtService;
        this.games = games;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor =
                MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }
        switch (accessor.getCommand()) {
            case CONNECT -> authenticate(accessor);
            case SUBSCRIBE -> authorizeSubscribe(accessor);
            default -> {
                // Other frames pass through unchanged.
            }
        }
        return message;
    }

    /** Verify the JWT on CONNECT and pin the identity to the session. */
    private void authenticate(StompHeaderAccessor accessor) {
        String header = accessor.getFirstNativeHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            throw new MessagingException("Missing or malformed Authorization header on STOMP CONNECT");
        }
        try {
            JwtPrincipal principal = jwtService.parseToken(header.substring(BEARER_PREFIX.length()));
            accessor.setUser(new StompPrincipal(principal.userId(), principal.username()));
        } catch (Exception e) {
            throw new MessagingException("Invalid JWT on STOMP CONNECT", e);
        }
    }

    /** A game topic is subscribable only by a participant of that game. */
    private void authorizeSubscribe(StompHeaderAccessor accessor) {
        String destination = accessor.getDestination();
        if (destination == null || !destination.startsWith(GAME_TOPIC_PREFIX)) {
            return; // Only game topics require a participation check.
        }
        UUID userId = currentUserId(accessor);
        UUID gameId;
        try {
            gameId = UUID.fromString(destination.substring(GAME_TOPIC_PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new MessagingException("Malformed game topic destination: " + destination, e);
        }
        if (!games.isParticipant(gameId, userId)) {
            throw new MessagingException("Not a participant of game " + gameId);
        }
    }

    private static UUID currentUserId(StompHeaderAccessor accessor) {
        Principal user = accessor.getUser();
        if (user instanceof StompPrincipal principal) {
            return principal.userId();
        }
        throw new MessagingException("Unauthenticated STOMP session");
    }
}
