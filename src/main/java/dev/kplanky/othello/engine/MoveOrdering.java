package dev.kplanky.othello.engine;

import java.util.ArrayList;
import java.util.List;

/**
 * Orders legal moves for alpha-beta search. Trying strong moves early can reduce the number of
 * nodes visited without changing the position's value. Ordering can break ties between equally good
 * moves.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
@FunctionalInterface
public interface MoveOrdering<S, M> {

    /**
     * Return a permutation of the legal moves, best first. Leave the input list unchanged.
     * Returning the original list is fine if no reordering is needed.
     */
    List<M> order(S state, List<M> moves);

    /** The identity ordering, leaves moves in {@link GameRules#getLegalMoves} order (no pruning aid). */
    static <S, M> MoveOrdering<S, M> none() {
        return (state, moves) -> moves;
    }

    /**
     * Tries {@code hint} first when legal, then orders the remaining moves with {@code base}.
     * Iterative deepening uses the best move from the previous depth as the hint.
     */
    static <S, M> MoveOrdering<S, M> hintFirst(M hint, MoveOrdering<S, M> base) {
        return (state, moves) -> {
            if (hint == null || !moves.contains(hint)) {
                return base.order(state, moves);
            }
            List<M> rest = new ArrayList<>(moves);
            rest.remove(hint);
            List<M> ordered = new ArrayList<>(moves.size());
            ordered.add(hint);
            ordered.addAll(base.order(state, rest));
            return ordered;
        };
    }
}
