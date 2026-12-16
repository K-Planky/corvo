package dev.kplanky.othello.engine.othello;

/**
 * A placement on square 0 through 63, indexed by {@code row * 8 + col}, or a pass marked by
 * {@link #PASS_SQUARE}. {@link OthelloRules} checks whether a pass is legal.
 */
public record OthelloMove(int square) {

    /** Sentinel square value denoting a pass. */
    public static final int PASS_SQUARE = -1;

    public OthelloMove {
        if (square != PASS_SQUARE && (square < 0 || square > 63)) {
            throw new IllegalArgumentException("square out of range: " + square);
        }
    }

    /** A disc placement on {@code square} (0..63). */
    public static OthelloMove at(int square) {
        if (square < 0 || square > 63) {
            throw new IllegalArgumentException("square out of range: " + square);
        }
        return new OthelloMove(square);
    }

    /** A pass. */
    public static OthelloMove pass() {
        return new OthelloMove(PASS_SQUARE);
    }

    public boolean isPass() {
        return square == PASS_SQUARE;
    }
}
