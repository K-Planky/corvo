package dev.kplanky.othello.leaderboard;

import dev.kplanky.othello.repository.LeaderboardRow;

/** Public leaderboard entry. Ties share a rank and higher percentiles indicate stronger ratings. */
public record LeaderboardEntry(String username, int rating, long rank, double percentile) {

    static LeaderboardEntry from(LeaderboardRow row) {
        return new LeaderboardEntry(
                row.getUsername(), row.getRating(), row.getRank(), row.getPercentile());
    }
}
