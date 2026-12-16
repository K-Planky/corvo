package dev.kplanky.othello.engine.othello;

import dev.kplanky.othello.engine.Evaluator;
import dev.kplanky.othello.engine.Player;

/**
 * Scores the difference in disc counts. The Easy bot uses this with a one-ply search to favour
 * immediate captures regardless of mobility or corner control.
 */
public final class DiscCountEvaluator implements Evaluator<OthelloState> {

    @Override
    public int evaluate(OthelloState state, Player perspective) {
        return Long.bitCount(state.discs(perspective)) - Long.bitCount(state.discs(perspective.opponent()));
    }
}
