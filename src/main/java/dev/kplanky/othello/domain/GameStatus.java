package dev.kplanky.othello.domain;

/** Use the game status to distinguish a bot win from a draw. Both have a null winner ID. */
public enum GameStatus {
    IN_PROGRESS,
    BLACK_WON,
    WHITE_WON,
    DRAW,
    ABANDONED
}
