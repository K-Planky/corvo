package dev.kplanky.othello.repository;

/** Spring Data binds the leaderboard query's column aliases to these getters by name. */
public interface LeaderboardRow {

    String getUsername();

    int getRating();

    /** Standard competition rank: 1 = top; ties share a rank and the next rank gaps (SQL {@code RANK()}). */
    long getRank();

    /** Percentile oriented higher = better: top ≈ 100, bottom ≈ 0 (the query inverts PERCENT_RANK). */
    double getPercentile();
}
