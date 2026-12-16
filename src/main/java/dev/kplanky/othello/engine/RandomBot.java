package dev.kplanky.othello.engine;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/**
 * Chooses uniformly among legal moves. The default uses {@link ThreadLocalRandom} on each call.
 * Supply a seeded {@link RandomGenerator} for reproducible choices.
 *
 * @param <S> the game state type
 * @param <M> the move type
 */
public final class RandomBot<S, M> implements Search<S, M> {

    private final GameRules<S, M> rules;

    /** Fixed source of randomness, or {@code null} to draw from {@link ThreadLocalRandom} per call. */
    private final RandomGenerator rng;

    public RandomBot(GameRules<S, M> rules) {
        this(rules, null);
    }

    public RandomBot(GameRules<S, M> rules, RandomGenerator rng) {
        this.rules = Objects.requireNonNull(rules, "rules");
        this.rng = rng;
    }

    @Override
    public M bestMove(S state) {
        List<M> moves = rules.getLegalMoves(state);
        if (moves.isEmpty()) {
            throw new IllegalStateException("no legal move available, the caller must pass");
        }
        RandomGenerator source = rng != null ? rng : ThreadLocalRandom.current();
        return moves.get(source.nextInt(moves.size()));
    }
}
