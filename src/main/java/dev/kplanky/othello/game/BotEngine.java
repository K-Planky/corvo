package dev.kplanky.othello.game;

import dev.kplanky.othello.config.BotProperties;
import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.engine.AlphaBetaSearch;
import dev.kplanky.othello.engine.EpsilonRandomSearch;
import dev.kplanky.othello.engine.Evaluator;
import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.GreedySearch;
import dev.kplanky.othello.engine.IterativeDeepeningSearch;
import dev.kplanky.othello.engine.MoveOrdering;
import dev.kplanky.othello.engine.Search;
import dev.kplanky.othello.engine.othello.DiscCountEvaluator;
import dev.kplanky.othello.engine.othello.OthelloEvaluator;
import dev.kplanky.othello.engine.othello.OthelloMove;
import dev.kplanky.othello.engine.othello.OthelloMoveOrdering;
import dev.kplanky.othello.engine.othello.OthelloState;
import java.time.Duration;
import java.util.random.RandomGenerator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Builds a fresh search for each move so concurrent games never share search counters. Easy
 * maximizes immediate captures. Medium uses fixed-depth alpha-beta. Both occasionally choose a
 * random legal move. Hard uses iterative deepening with a depth cap and time budget.
 */
@Component
public class BotEngine {

    private final GameRules<OthelloState, OthelloMove> rules;
    private final Evaluator<OthelloState> evaluator;
    private final Evaluator<OthelloState> discCount;
    private final MoveOrdering<OthelloState, OthelloMove> ordering;
    private final BotProperties properties;

    /** A seeded generator makes the random choices reproducible in tests. */
    private final RandomGenerator rng;

    @Autowired
    public BotEngine(GameRules<OthelloState, OthelloMove> rules, BotProperties properties) {
        this(rules, properties, null);
    }

    BotEngine(GameRules<OthelloState, OthelloMove> rules, BotProperties properties, RandomGenerator rng) {
        this.rules = rules;
        this.properties = properties;
        this.evaluator = new OthelloEvaluator();
        this.discCount = new DiscCountEvaluator();
        this.ordering = new OthelloMoveOrdering();
        this.rng = rng;
    }

    /** Limits Hard's search budget while an HTTP request is waiting. */
    public Search<OthelloState, OthelloMove> searchFor(BotDifficulty difficulty) {
        return searchWithHardBudget(difficulty, cappedHardBudget());
    }

    /** Allows Hard the full configured budget on a background worker. */
    public Search<OthelloState, OthelloMove> asyncSearchFor(BotDifficulty difficulty) {
        return searchWithHardBudget(difficulty, properties.hard().budget());
    }

    private Search<OthelloState, OthelloMove> searchWithHardBudget(BotDifficulty difficulty, Duration hardBudget) {
        return switch (difficulty) {
            case EASY -> new EpsilonRandomSearch<>(
                    rules, new GreedySearch<>(rules, discCount), properties.easy().epsilon(), rng);
            case MEDIUM -> new EpsilonRandomSearch<>(
                    rules,
                    new AlphaBetaSearch<>(rules, evaluator, ordering, properties.medium().depth()),
                    properties.medium().epsilon(),
                    rng);
            case HARD -> new IterativeDeepeningSearch<>(
                    rules, evaluator, ordering, hardBudget, properties.hard().maxDepth());
        };
    }

    private Duration cappedHardBudget() {
        Duration budget = properties.hard().budget();
        Duration cap = properties.syncThinkCap();
        return budget.compareTo(cap) <= 0 ? budget : cap;
    }

    /** Fixed difficulty rating stored on the game. Practice games do not affect player Elo. */
    public int ratingFor(BotDifficulty difficulty) {
        return difficulty.rating();
    }
}
