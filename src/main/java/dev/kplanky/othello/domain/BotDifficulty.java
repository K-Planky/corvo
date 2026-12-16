package dev.kplanky.othello.domain;

/** Bot difficulty and the fixed rating recorded on each practice game. */
public enum BotDifficulty {
    EASY(1000),
    MEDIUM(1500),
    HARD(1800);

    private final int rating;

    BotDifficulty(int rating) {
        this.rating = rating;
    }

    /** Practice games leave the player's Elo unchanged. */
    public int rating() {
        return rating;
    }
}
