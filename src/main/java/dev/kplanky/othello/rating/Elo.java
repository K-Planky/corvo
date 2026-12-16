package dev.kplanky.othello.rating;

/**
 * Elo arithmetic for rated PvP games. Each player's change is K times the difference between their
 * actual and expected scores, rounded to the nearest integer.
 */
public final class Elo {

    /** A larger K helps ratings converge quickly in a small player pool. */
    public static final int K = 32;

    public static final double WIN = 1.0;

    public static final double DRAW = 0.5;

    public static final double LOSS = 0.0;

    private Elo() {}

    /** The expected score of a player rated {@code rating} facing an opponent rated {@code opponentRating}. */
    public static double expectedScore(int rating, int opponentRating) {
        return 1.0 / (1.0 + Math.pow(10.0, (opponentRating - rating) / 400.0));
    }

    /**
     * Returns the new rating after a {@link #WIN}, {@link #DRAW} or {@link #LOSS}. The two players'
     * changes sum to zero before rounding.
     */
    public static int updatedRating(int rating, int opponentRating, double score) {
        return rating + (int) Math.round(K * (score - expectedScore(rating, opponentRating)));
    }
}
