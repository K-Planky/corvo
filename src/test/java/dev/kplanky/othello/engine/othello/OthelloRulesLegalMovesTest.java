package dev.kplanky.othello.engine.othello;

import dev.kplanky.othello.engine.Player;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OthelloRulesLegalMovesTest {

    private final OthelloRules rules = new OthelloRules();

    private List<Integer> legalSquares(OthelloState state) {
        return rules.getLegalMoves(state).stream().map(OthelloMove::square).sorted().toList();
    }

    @Test
    void blackOpeningHasTheFourKnownMoves() {
        // In ascending square order, Black can open on d3, c4, f5 or e6.
        assertThat(legalSquares(OthelloState.initial())).containsExactly(19, 26, 37, 44);
    }

    @Test
    void whiteToMoveFromStartHasTheMirroredFourMoves() {
        // With White to move, the four legal squares are e3, f4, c5 and d6.
        long black = (1L << 28) | (1L << 35);
        long white = (1L << 27) | (1L << 36);
        OthelloState whiteToMove = new OthelloState(black, white, Player.WHITE, 0);

        assertThat(legalSquares(whiteToMove)).containsExactly(20, 29, 34, 43);
    }

    @Test
    void runOffTheRightEdgeDoesNotWrapToTheNextRow() {
        // Black can capture b1 by playing a1. The line through g1 and h1 must stop at the right
        // edge, or it would make a2 appear legal.
        long black = (1L << 2) | (1L << 5);            // c1, f1
        long white = (1L << 1) | (1L << 6) | (1L << 7); // b1, g1, h1
        OthelloState state = new OthelloState(black, white, Player.BLACK, 0);

        assertThat(legalSquares(state)).containsExactly(0);
        assertThat(OthelloRules.legalMoveMask(state) & (1L << 8))
                .as("a2 (square 8) must not appear via right-edge wraparound")
                .isZero();
    }

    @Test
    void captureStartingAtTheLeftEdgeWorks() {
        // Black can play d1 to bracket b1 and c1 against the disc on the left edge.
        long black = 1L << 0;                          // a1
        long white = (1L << 1) | (1L << 2);            // b1, c1
        OthelloState state = new OthelloState(black, white, Player.BLACK, 0);

        assertThat(legalSquares(state)).containsExactly(3);
    }

    @Test
    void positionWithNoBracketsHasNoLegalMoves() {
        // Two adjacent discs of the same colour leave nothing to bracket.
        long black = (1L << 0) | (1L << 1); // a1, b1, both black, no opponent discs
        OthelloState state = new OthelloState(black, 0L, Player.BLACK, 0);

        assertThat(rules.getLegalMoves(state)).isEmpty();
    }

    @Test
    void legalMovesAreReturnedInAscendingSquareOrder() {
        List<OthelloMove> moves = rules.getLegalMoves(OthelloState.initial());
        assertThat(moves).extracting(OthelloMove::square).isSorted();
    }
}
