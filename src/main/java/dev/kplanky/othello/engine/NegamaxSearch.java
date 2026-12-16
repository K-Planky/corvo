package dev.kplanky.othello.engine;

import java.util.List;
import java.util.Objects;

/**
 * Full-width negamax provides a reference for {@link AlphaBetaSearch}. Each node maximizes the
 * negated score of its children because a change of turn reverses the evaluator's perspective. A
 * forced pass also changes turns and consumes a ply.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public final class NegamaxSearch<S, M> implements Search<S, M> {

    /** This lower bound can be negated safely when the search switches sides. */
    private static final int NEG_INF = -Integer.MAX_VALUE;

    private final GameRules<S, M> rules;
    private final Evaluator<S> evaluator;
    private final int depth;

    private long nodes;

    /**
     * Evaluator scores must be safe to negate, which excludes {@code Integer.MIN_VALUE}.
     *
     * @param depth number of plies to search, at least one
     */
    public NegamaxSearch(GameRules<S, M> rules, Evaluator<S> evaluator, int depth) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
        if (depth < 1) {
            throw new IllegalArgumentException("depth must be >= 1, was " + depth);
        }
        this.depth = depth;
    }

    /** Nodes visited by the last {@link #bestMove} call, excluding the root. */
    public long nodesEvaluated() {
        return nodes;
    }

    @Override
    public M bestMove(S state) {
        nodes = 0;
        List<M> moves = rules.getLegalMoves(state);
        if (moves.isEmpty()) {
            throw new IllegalStateException("no legal move available, the caller must pass");
        }

        M best = null;
        int bestScore = NEG_INF;
        for (M move : moves) {
            // Child value is from the opponent's perspective; negate to score it for the mover.
            int score = -search(rules.applyMove(state, move), depth - 1);
            if (best == null || score > bestScore) { // strict ">" keeps the earliest move on ties
                bestScore = score;
                best = move;
            }
        }
        return best;
    }

    /**
     * Negamax value of {@code state} from its side-to-move's perspective, searched {@code depth}
     * plies. Leaves (depth exhausted or a terminal position) are scored directly by the evaluator.
     */
    private int search(S state, int depth) {
        nodes++;
        if (depth == 0 || rules.isTerminal(state)) {
            return evaluator.evaluate(state, rules.currentPlayer(state));
        }
        List<M> moves = rules.getLegalMoves(state);
        if (moves.isEmpty()) {
            // Non-terminal with no move: a forced pass. It flips perspective like any move, so it is
            // negated and consumes a ply (a consecutive double pass then ends the game, terminating).
            return -search(rules.pass(state), depth - 1);
        }
        int best = NEG_INF;
        for (M move : moves) {
            best = Math.max(best, -search(rules.applyMove(state, move), depth - 1));
        }
        return best;
    }
}
