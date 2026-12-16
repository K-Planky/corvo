package dev.kplanky.othello.engine.othello;

import dev.kplanky.othello.engine.MoveOrdering;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Orders moves by square to help alpha-beta prune early. Corners come first because they cannot
 * flip. Adjacent C-squares and especially diagonal X-squares come last because they can give a
 * corner away. These fixed weights guide exploration only. {@link OthelloEvaluator} scores the
 * resulting positions.
 */
public final class OthelloMoveOrdering implements MoveOrdering<OthelloState, OthelloMove> {

    /** Per-square preference, indexed {@code row*8+col} (a1 = 0). Higher = try earlier. */
    private static final int[] SQUARE_VALUE = {
            120, -20,  20,   5,   5,  20, -20, 120,
            -20, -40,  -5,  -5,  -5,  -5, -40, -20,
             20,  -5,  15,   3,   3,  15,  -5,  20,
              5,  -5,   3,   3,   3,   3,  -5,   5,
              5,  -5,   3,   3,   3,   3,  -5,   5,
             20,  -5,  15,   3,   3,  15,  -5,  20,
            -20, -40,  -5,  -5,  -5,  -5, -40, -20,
            120, -20,  20,   5,   5,  20, -20, 120,
    };

    private static final Comparator<OthelloMove> BY_SQUARE_VALUE_DESC =
            Comparator.comparingInt((OthelloMove move) -> SQUARE_VALUE[move.square()]).reversed();

    @Override
    public List<OthelloMove> order(OthelloState state, List<OthelloMove> moves) {
        if (moves.size() < 2) {
            return moves; // nothing to reorder
        }
        List<OthelloMove> ordered = new ArrayList<>(moves);
        ordered.sort(BY_SQUARE_VALUE_DESC); // stable: equal-weight moves keep their input order
        return ordered;
    }
}
