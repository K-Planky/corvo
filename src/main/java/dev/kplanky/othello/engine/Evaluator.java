package dev.kplanky.othello.engine;

/**
 * Scores positions independently of {@link GameRules} so different strategies can evaluate the same
 * legal moves.
 *
 * @param <S> the game state type
 */
@FunctionalInterface
public interface Evaluator<S> {

    /**
     * Higher scores favour {@code perspective}. Negamax requires the opponent's score for the same
     * position to be the exact negation.
     */
    int evaluate(S state, Player perspective);
}
