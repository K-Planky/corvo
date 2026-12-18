package dev.kplanky.othello.user.dto;

import dev.kplanky.othello.domain.RatingHistory;
import dev.kplanky.othello.domain.User;
import java.util.List;
import java.util.UUID;

/** Public profile with ranked results and rating changes in chronological order. */
public record UserStatsResponse(
        UUID id,
        String username,
        Integer eloRating,
        int gamesPlayed,
        int wins,
        int losses,
        int draws,
        List<RatingHistoryEntry> ratingHistory) {

    public static UserStatsResponse of(User user, List<RatingHistory> history) {
        return new UserStatsResponse(
                user.getId(),
                user.getUsername(),
                user.isGuest() ? null : user.getEloRating(),
                user.getGamesPlayed(),
                user.getWins(),
                user.getLosses(),
                user.getDraws(),
                history.stream().map(RatingHistoryEntry::from).toList());
    }
}
