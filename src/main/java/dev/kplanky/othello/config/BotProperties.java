package dev.kplanky.othello.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Search settings under {@code bot.*}. Hard uses its full budget on the worker pool.
 * {@code syncThinkCap} limits searches on the request thread, including the opening move and
 * replies when {@code asyncReply} is disabled.
 */
@ConfigurationProperties(prefix = "bot")
public record BotProperties(Easy easy, Medium medium, Hard hard, Duration syncThinkCap, Boolean asyncReply) {

    /**
     * Easy chooses the largest immediate disc gain, with probability {@code epsilon} of a random
     * move.
     */
    public record Easy(Double epsilon) {
        public Easy {
            if (epsilon == null) {
                epsilon = 0.30;
            }
            requireUnitRange(epsilon, "bot.easy.epsilon");
        }
    }

    /**
     * Medium searches {@code depth} plies with alpha-beta and chooses randomly with probability
     * {@code epsilon}.
     */
    public record Medium(Integer depth, Double epsilon) {
        public Medium {
            if (depth == null) {
                depth = 3;
            }
            if (epsilon == null) {
                epsilon = 0.10;
            }
            requireAtLeastOne(depth, "bot.medium.depth");
            requireUnitRange(epsilon, "bot.medium.epsilon");
        }
    }

    /** Hard uses iterative deepening up to {@code maxDepth} plies within the time budget. */
    public record Hard(Integer maxDepth, Duration budget) {
        public Hard {
            if (maxDepth == null) {
                maxDepth = 5;
            }
            if (budget == null) {
                budget = Duration.ofMillis(1200);
            }
            requireAtLeastOne(maxDepth, "bot.hard.max-depth");
            if (budget.isZero() || budget.isNegative()) {
                throw new IllegalArgumentException("bot.hard.budget must be positive, was " + budget);
            }
        }
    }

    public BotProperties {
        if (easy == null) {
            easy = new Easy(null);
        }
        if (medium == null) {
            medium = new Medium(null, null);
        }
        if (hard == null) {
            hard = new Hard(null, null);
        }
        if (syncThinkCap == null) {
            syncThinkCap = Duration.ofSeconds(1);
        }
        if (asyncReply == null) {
            asyncReply = Boolean.TRUE;
        }
    }

    private static void requireUnitRange(double epsilon, String property) {
        if (Double.isNaN(epsilon) || epsilon < 0.0 || epsilon > 1.0) {
            throw new IllegalArgumentException(property + " must be within [0, 1], was " + epsilon);
        }
    }

    private static void requireAtLeastOne(int depth, String property) {
        if (depth < 1) {
            throw new IllegalArgumentException(property + " must be >= 1, was " + depth);
        }
    }
}
