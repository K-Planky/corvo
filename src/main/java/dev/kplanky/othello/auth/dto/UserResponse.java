package dev.kplanky.othello.auth.dto;

import dev.kplanky.othello.domain.User;
import java.util.UUID;

/** Public view of a user, never exposes the password hash. */
public record UserResponse(UUID id, String username, boolean guest, Integer eloRating) {

    public static UserResponse from(User user) {
        return new UserResponse(
                user.getId(), user.getUsername(), user.isGuest(), user.isGuest() ? null : user.getEloRating());
    }
}
