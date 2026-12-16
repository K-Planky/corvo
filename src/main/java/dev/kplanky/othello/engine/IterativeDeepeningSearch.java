package dev.kplanky.othello.engine;

import java.time.Duration;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/**
 * Runs {@link AlphaBetaSearch} at increasing depths and tries the previous best move first to
 * encourage early cutoffs. Depth one always completes, even if it exceeds the budget. A timeout at
 * a deeper level discards that iteration and returns the last completed result.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public final class IterativeDeepeningSearch<S, M> implements Search<S, M> {

    /** Bounds repeated searches when the entire remaining game fits within the budget. */
    private static final int DEFAULT_MAX_DEPTH = 64;

    private final GameRules<S, M> rules;
    private final Evaluator<S> evaluator;
    private final MoveOrdering<S, M> ordering;
    private final long budgetNanos;
    private final BooleanSupplier injectedAbort; // non-null only for deterministic tests
    private final int maxDepth;

    /** The move chosen plus the deepest fully completed search depth that produced it. */
    public record Progress<M>(M move, int completedDepth) {}

    /**
     * @param budget   wall-clock time budget per move; must be positive.
     * @param ordering the base move ordering deeper iterations build on (the previous best is tried
     *                 ahead of it).
     */
    public IterativeDeepeningSearch(GameRules<S, M> rules, Evaluator<S> evaluator,
                                    MoveOrdering<S, M> ordering, Duration budget) {
        this(rules, evaluator, ordering, budget, DEFAULT_MAX_DEPTH);
    }

    /**
     * Limits search depth even when there is time left. Hard uses this cap to bound its playing
     * strength on fast machines.
     *
     * @param maxDepth deepest iteration to run, at least one
     */
    public IterativeDeepeningSearch(GameRules<S, M> rules, Evaluator<S> evaluator,
                                    MoveOrdering<S, M> ordering, Duration budget, int maxDepth) {
        this(rules, evaluator, ordering, requirePositiveNanos(budget), null, maxDepth);
    }

    /**
     * An explicit timeout predicate lets tests interrupt a specific iteration deterministically.
     */
    IterativeDeepeningSearch(GameRules<S, M> rules, Evaluator<S> evaluator, MoveOrdering<S, M> ordering,
                             BooleanSupplier outOfTime, int maxDepth) {
        this(rules, evaluator, ordering, 0L, Objects.requireNonNull(outOfTime, "outOfTime"), maxDepth);
    }

    private IterativeDeepeningSearch(GameRules<S, M> rules, Evaluator<S> evaluator, MoveOrdering<S, M> ordering,
                                     long budgetNanos, BooleanSupplier injectedAbort, int maxDepth) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
        this.ordering = Objects.requireNonNull(ordering, "ordering");
        if (maxDepth < 1) {
            throw new IllegalArgumentException("maxDepth must be >= 1, was " + maxDepth);
        }
        this.budgetNanos = budgetNanos;
        this.injectedAbort = injectedAbort;
        this.maxDepth = maxDepth;
    }

    /** The wall-clock budget per move ({@link Duration#ZERO} for the predicate-driven test seam). */
    public Duration budget() {
        return Duration.ofNanos(budgetNanos);
    }

    /** The deepest iteration this search will run, however generous the budget. */
    public int maxDepth() {
        return maxDepth;
    }

    @Override
    public M bestMove(S state) {
        return deepen(state).move();
    }

    /**
     * Returns the move and its deepest completed iteration. Each call creates its own alpha-beta
     * searches so concurrent games have independent counters.
     */
    public Progress<M> deepen(S state) {
        BooleanSupplier outOfTime = injectedAbort != null ? injectedAbort : deadlineFromNow();

        // Depth 1 is uninterruptible: it guarantees a legal move to return whatever the budget is.
        M best = new AlphaBetaSearch<>(rules, evaluator, ordering, 1).bestMove(state);
        int completed = 1;

        for (int depth = 2; depth <= maxDepth; depth++) {
            if (outOfTime.getAsBoolean()) {
                break; // no time even to start the next iteration
            }
            MoveOrdering<S, M> pvFirst = MoveOrdering.hintFirst(best, ordering);
            AlphaBetaSearch<S, M> search = new AlphaBetaSearch<>(rules, evaluator, pvFirst, outOfTime, depth);
            try {
                best = search.bestMove(state);
                completed = depth;
            } catch (AlphaBetaSearch.SearchAborted aborted) {
                break; // budget hit mid-iteration, keep the last fully completed depth's move
            }
        }
        return new Progress<>(best, completed);
    }

    private BooleanSupplier deadlineFromNow() {
        long deadline = System.nanoTime() + budgetNanos;
        return () -> System.nanoTime() >= deadline;
    }

    private static long requirePositiveNanos(Duration budget) {
        Objects.requireNonNull(budget, "budget");
        if (budget.isZero() || budget.isNegative()) {
            throw new IllegalArgumentException("budget must be positive, was " + budget);
        }
        return budget.toNanos();
    }
}
