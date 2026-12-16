package dev.kplanky.othello.engine.othello;

import dev.kplanky.othello.engine.Evaluator;
import dev.kplanky.othello.engine.Player;

/**
 * Scores both sides with the same weights so switching perspective negates the result. As the board
 * fills, mobility matters less and disc count matters more. The weights interpolate linearly
 * between the opening and a full board.
 *
 * <p>Corner discs can never flip. Adjacent squares risk giving a corner away, so their penalty
 * applies only until the corner is occupied. Diagonal neighbours (X-squares) carry a larger penalty
 * than orthogonal neighbours (C-squares).
 */
public final class OthelloEvaluator implements Evaluator<OthelloState> {

    /** Corner discs also contribute to the disc count. */
    private static final int CORNER_WEIGHT = 80;
    private static final int X_SQUARE_PENALTY = 24;
    private static final int C_SQUARE_PENALTY = 8;

    private static final int MOBILITY_WEIGHT_OPENING = 15;
    private static final int MOBILITY_WEIGHT_ENDGAME = 1;
    private static final int PARITY_WEIGHT_OPENING = 1;
    private static final int PARITY_WEIGHT_ENDGAME = 20;

    private static final int OPENING_DISCS = 4;   // the four centre discs of the initial position
    private static final int FULL_BOARD_DISCS = 64;
    private static final int PHASE_SPAN = FULL_BOARD_DISCS - OPENING_DISCS; // 60

    /** The four corner squares (a1, h1, a8, h8), indexed {@code row*8+col}. */
    private static final int[] CORNER = {0, 7, 56, 63};
    /** The four corners as a single mask, derived from {@link #CORNER} so there is one source of truth. */
    private static final long CORNER_MASK = maskOf(CORNER);
    /** The X-square (diagonal neighbour) of {@link #CORNER}[i]: b2, g2, b7, g7. */
    private static final int[] X_SQUARE = {9, 14, 49, 54};
    /** The two C-squares (orthogonal neighbours) of {@link #CORNER}[i], as a mask. */
    private static final long[] C_SQUARES = {
            sq(1) | sq(8),    // b1, a2  → a1
            sq(6) | sq(15),   // g1, h2  → h1
            sq(48) | sq(57),  // a7, b8  → a8
            sq(55) | sq(62),  // h7, g8  → h8
    };

    private static long sq(int square) {
        return 1L << square;
    }

    @Override
    public int evaluate(OthelloState state, Player perspective) {
        Player opponent = perspective.opponent();
        long mine = state.discs(perspective);
        long theirs = state.discs(opponent);
        int filled = Long.bitCount(state.occupied());

        int cornerNet = bitCountDiff(mine & CORNER_MASK, theirs & CORNER_MASK);
        int adjacencyPenalty = adjacencyPenalty(state, mine) - adjacencyPenalty(state, theirs);

        long empty = ~state.occupied();
        int mobilityNet = Long.bitCount(OthelloRules.legalMoveMask(mine, theirs, empty))
                - Long.bitCount(OthelloRules.legalMoveMask(theirs, mine, empty));
        int parityNet = Long.bitCount(mine) - Long.bitCount(theirs);

        return CORNER_WEIGHT * cornerNet
                - adjacencyPenalty
                + mobilityWeight(filled) * mobilityNet
                + parityWeight(filled) * parityNet;
    }

    /** Weighted penalty for {@code discs} sitting next to a still-empty corner. */
    private static int adjacencyPenalty(OthelloState state, long discs) {
        long empty = ~state.occupied();
        int penalty = 0;
        for (int i = 0; i < CORNER.length; i++) {
            if ((empty & sq(CORNER[i])) == 0L) {
                continue; // corner already settled, the adjacent squares are no longer dangerous
            }
            if ((discs & sq(X_SQUARE[i])) != 0L) {
                penalty += X_SQUARE_PENALTY;
            }
            penalty += Long.bitCount(discs & C_SQUARES[i]) * C_SQUARE_PENALTY;
        }
        return penalty;
    }

    /** Mobility weight at the given disc count: high in the opening, fading toward the endgame. */
    static int mobilityWeight(int filled) {
        return lerpByPhase(MOBILITY_WEIGHT_OPENING, MOBILITY_WEIGHT_ENDGAME, filled);
    }

    /** Parity weight at the given disc count: negligible in the opening, dominant in the endgame. */
    static int parityWeight(int filled) {
        return lerpByPhase(PARITY_WEIGHT_OPENING, PARITY_WEIGHT_ENDGAME, filled);
    }

    /**
     * Interpolate by disc count, clamping positions outside the range from {@value #OPENING_DISCS}
     * to {@value #FULL_BOARD_DISCS} occupied squares.
     */
    private static int lerpByPhase(int opening, int endgame, int filled) {
        int progress = Math.max(0, Math.min(PHASE_SPAN, filled - OPENING_DISCS));
        return opening + (endgame - opening) * progress / PHASE_SPAN;
    }

    private static long maskOf(int[] squares) {
        long mask = 0L;
        for (int square : squares) {
            mask |= sq(square);
        }
        return mask;
    }

    private static int bitCountDiff(long a, long b) {
        return Long.bitCount(a) - Long.bitCount(b);
    }
}
