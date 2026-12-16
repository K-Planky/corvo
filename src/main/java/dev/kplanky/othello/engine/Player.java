package dev.kplanky.othello.engine;

/** The two sides in a game. Black moves first in Othello. */
public enum Player {
    BLACK,
    WHITE;

    /** The side whose turn it becomes after this player moves or passes. */
    public Player opponent() {
        return this == BLACK ? WHITE : BLACK;
    }
}
