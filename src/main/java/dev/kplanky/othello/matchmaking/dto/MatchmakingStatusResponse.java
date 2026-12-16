package dev.kplanky.othello.matchmaking.dto;

import java.util.UUID;

/**
 * A {@code MATCHED} response includes the new game ID. A {@code QUEUED} player waits for a match
 * notification.
 */
public record MatchmakingStatusResponse(String status, UUID gameId) {

    public static final String QUEUED = "QUEUED";
    public static final String MATCHED = "MATCHED";

    public static MatchmakingStatusResponse queued() {
        return new MatchmakingStatusResponse(QUEUED, null);
    }

    public static MatchmakingStatusResponse matched(UUID gameId) {
        return new MatchmakingStatusResponse(MATCHED, gameId);
    }
}
