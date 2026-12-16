package dev.kplanky.othello.engine;

/**
 * Selects a move from a game position. Implementations can share the same rules while varying
 * search depth, move ordering and evaluation.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public interface Search<S, M> {

    /**
     * Chooses from {@link GameRules#getLegalMoves}. The caller handles a forced pass and must
     * supply a position with at least one legal move.
     */
    M bestMove(S state);
}
