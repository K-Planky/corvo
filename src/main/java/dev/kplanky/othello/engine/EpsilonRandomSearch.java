package dev.kplanky.othello.engine;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/**
 * Chooses a uniformly random legal move with probability {@code epsilon} and delegates to the
 * wrapped search otherwise. Easy and Medium use this to vary their play. Supply a seeded
 * {@link RandomGenerator} for repeatable tests.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public final class EpsilonRandomSearch<S, M> implements Search<S, M> {

    private final GameRules<S, M> rules;
    private final Search<S, M> delegate;
    private final double epsilon;

    /** Fixed source of randomness, or {@code null} to draw from {@link ThreadLocalRandom} per call. */
    private final RandomGenerator rng;

    /**
     * @param epsilon probability of playing a random legal move instead of the delegate's choice;
     *                must be within {@code [0, 1]}. 0 always delegates; 1 is {@link RandomBot}.
     */
    public EpsilonRandomSearch(GameRules<S, M> rules, Search<S, M> delegate, double epsilon, RandomGenerator rng) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        if (Double.isNaN(epsilon) || epsilon < 0.0 || epsilon > 1.0) {
            throw new IllegalArgumentException("epsilon must be within [0, 1], was " + epsilon);
        }
        this.epsilon = epsilon;
        this.rng = rng;
    }

    /** The wrapped search that chooses the non-blunder moves. */
    public Search<S, M> delegate() {
        return delegate;
    }

    /** The probability of playing a random legal move instead of the delegate's choice. */
    public double epsilon() {
        return epsilon;
    }

    @Override
    public M bestMove(S state) {
        List<M> moves = rules.getLegalMoves(state);
        if (moves.isEmpty()) {
            throw new IllegalStateException("no legal move available, the caller must pass");
        }
        RandomGenerator source = rng != null ? rng : ThreadLocalRandom.current();
        if (source.nextDouble() < epsilon) {
            return moves.get(source.nextInt(moves.size()));
        }
        return delegate.bestMove(state);
    }
}
