package dev.kplanky.othello.engine;

import java.util.List;
import java.util.Objects;

/**
 * Evaluates each legal move one ply ahead from the mover's perspective. The Easy bot combines this
 * search with disc counts and {@link EpsilonRandomSearch}.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public final class GreedySearch<S, M> implements Search<S, M> {

    private final GameRules<S, M> rules;
    private final Evaluator<S> evaluator;

    public GreedySearch(GameRules<S, M> rules, Evaluator<S> evaluator) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
    }

    /** The evaluator whose one-ply score this greedy maximises. */
    public Evaluator<S> evaluator() {
        return evaluator;
    }

    @Override
    public M bestMove(S state) {
        Player perspective = rules.currentPlayer(state);
        List<M> moves = rules.getLegalMoves(state);
        if (moves.isEmpty()) {
            throw new IllegalStateException("no legal move available, the caller must pass");
        }

        // Seed from the first legal move (not Integer.MIN_VALUE) so the method is total even if an
        // evaluator returns Integer.MIN_VALUE for every move; ties keep the earliest move.
        M best = moves.get(0);
        int bestScore = evaluator.evaluate(rules.applyMove(state, best), perspective);
        for (M move : moves.subList(1, moves.size())) {
            int score = evaluator.evaluate(rules.applyMove(state, move), perspective);
            if (score > bestScore) {
                bestScore = score;
                best = move;
            }
        }
        return best;
    }
}
