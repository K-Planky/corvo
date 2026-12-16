package dev.kplanky.othello.engine;

import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Fixed-depth negamax with alpha-beta pruning. Once a move scores at least {@code beta}, the
 * opponent can avoid this branch, so the remaining moves can be skipped. Equal scores favour the
 * first move searched.
 *
 * <p>Scores and window bounds must be safe to negate. The evaluator must never return
 * {@code Integer.MIN_VALUE}.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public final class AlphaBetaSearch<S, M> implements Search<S, M> {

    /** Symmetric bounds avoid overflow when negating the search window. */
    private static final int NEG_INF = -Integer.MAX_VALUE;
    private static final int POS_INF = Integer.MAX_VALUE;

    private static final BooleanSupplier NEVER_ABORT = () -> false;

    private final GameRules<S, M> rules;
    private final Evaluator<S> evaluator;
    private final MoveOrdering<S, M> ordering;
    private final BooleanSupplier abort;
    private final int depth;

    private long nodes;

    /**
     * Unwinds a timed-out search. Iterative deepening catches this and keeps the last completed
     * result. Skipping the stack trace keeps this routine cancellation cheap.
     */
    public static final class SearchAborted extends RuntimeException {
        public SearchAborted() {
            super(null, null, false, false);
        }
    }

    /**
     * Searches moves in the order returned by {@link GameRules#getLegalMoves}.
     *
     * @param depth number of plies to search, at least one
     */
    public AlphaBetaSearch(GameRules<S, M> rules, Evaluator<S> evaluator, int depth) {
        this(rules, evaluator, MoveOrdering.none(), NEVER_ABORT, depth);
    }

    /**
     * Orders moves at each node so promising moves can trigger earlier cutoffs.
     *
     * @param depth number of plies to search, at least one
     */
    public AlphaBetaSearch(GameRules<S, M> rules, Evaluator<S> evaluator, MoveOrdering<S, M> ordering, int depth) {
        this(rules, evaluator, ordering, NEVER_ABORT, depth);
    }

    /**
     * Checks {@code abort} before visiting each child and throws {@link SearchAborted} when it
     * returns true.
     *
     * @param depth number of plies to search, at least one
     */
    public AlphaBetaSearch(GameRules<S, M> rules, Evaluator<S> evaluator, MoveOrdering<S, M> ordering,
                           BooleanSupplier abort, int depth) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
        this.ordering = Objects.requireNonNull(ordering, "ordering");
        this.abort = Objects.requireNonNull(abort, "abort");
        if (depth < 1) {
            throw new IllegalArgumentException("depth must be >= 1, was " + depth);
        }
        this.depth = depth;
    }

    /** Nodes visited by the last {@link #bestMove} call, excluding the root. */
    public long nodesEvaluated() {
        return nodes;
    }

    /** The fixed number of plies searched from the root. */
    public int depth() {
        return depth;
    }

    @Override
    public M bestMove(S state) {
        nodes = 0;
        List<M> moves = rules.getLegalMoves(state);
        if (moves.isEmpty()) {
            throw new IllegalStateException("no legal move available, the caller must pass");
        }
        moves = ordering.order(state, moves);

        M best = null;
        int bestScore = NEG_INF;
        int alpha = NEG_INF; // the root has no parent, so beta stays +inf (no root-level cutoff)
        for (M move : moves) {
            // Negate the opponent's score and reverse the bounds for their turn.
            int score = -search(rules.applyMove(state, move), depth - 1, -POS_INF, -alpha);
            if (best == null || score > bestScore) { // strict ">" keeps the earliest move on ties
                bestScore = score;
                best = move;
                alpha = score;
            }
        }
        return best;
    }

    /**
     * Alpha-beta negamax value of {@code state} from its side-to-move's perspective, searched
     * {@code depth} plies within the window {@code [alpha, beta]}. Leaves (depth exhausted or a
     * terminal position) are scored directly by the evaluator.
     */
    private int search(S state, int depth, int alpha, int beta) {
        if (abort.getAsBoolean()) {
            throw new SearchAborted();
        }
        nodes++;
        if (depth == 0 || rules.isTerminal(state)) {
            return evaluator.evaluate(state, rules.currentPlayer(state));
        }
        List<M> moves = rules.getLegalMoves(state);
        if (moves.isEmpty()) {
            // A forced pass consumes a ply and reverses the search window.
            return -search(rules.pass(state), depth - 1, -beta, -alpha);
        }
        moves = ordering.order(state, moves);
        int best = NEG_INF;
        for (M move : moves) {
            int score = -search(rules.applyMove(state, move), depth - 1, -beta, -alpha);
            if (score > best) {
                best = score;
            }
            if (best > alpha) {
                alpha = best;
            }
            if (alpha >= beta) {
                break; // beta cutoff: the parent would never allow play to reach this node
            }
        }
        return best;
    }
}
