package dev.kplanky.othello.ws;

import java.security.Principal;
import java.util.UUID;

/**
 * Uses the authenticated user ID as the principal name so the broker can route personal
 * notifications across the user's sessions.
 */
public record StompPrincipal(UUID userId, String username) implements Principal {

    @Override
    public String getName() {
        return userId.toString();
    }
}
