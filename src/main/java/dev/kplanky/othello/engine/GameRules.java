package dev.kplanky.othello.engine;

import java.util.List;
import java.util.Optional;

/**
 * Rules shared by the game service and search algorithms. Applying a move must leave the original
 * state intact so a search can explore alternative moves from it.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public interface GameRules<S, M> {

    /** The starting position with the side-to-move set to whoever moves first. */
    S initialState();

    /** The side whose turn it is in {@code state}. */
    Player currentPlayer(S state);

    /** Legal moves for the current player. An empty list in a live game forces a pass. */
    List<M> getLegalMoves(S state);

    /** Applies {@code move} to {@code state}, returning the resulting (new) state. */
    S applyMove(S state, M move);

    /**
     * Advances a forced pass when a live position has no legal moves. Search calls this directly
     * because there is no move in the list to apply. Games without a pass rule should mark such
     * positions terminal.
     */
    default S pass(S state) {
        throw new UnsupportedOperationException("this game has no pass rule");
    }

    /** Whether {@code state} is an ended game. */
    boolean isTerminal(S state);

    /** The winner when terminal; empty for a draw or a non-terminal state. */
    Optional<Player> winner(S state);
}
