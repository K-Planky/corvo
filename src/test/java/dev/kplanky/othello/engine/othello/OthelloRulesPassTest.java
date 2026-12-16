package dev.kplanky.othello.engine.othello;

import dev.kplanky.othello.engine.Player;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A forced pass changes the turn and pass count while preserving both bitboards. */
class OthelloRulesPassTest {

    private final OthelloRules rules = new OthelloRules();

    private static long bit(int square) {
        return 1L << square;
    }

    /**
     * Black cannot bracket the White discs on a1 and b1 against the board edge. White can play d1
     * to capture Black's disc on c1.
     */
    private static OthelloState blackHasNoMoveWhiteDoes(int consecutivePasses) {
        long black = bit(2);            // c1
        long white = bit(0) | bit(1);   // a1, b1
        OthelloState state = new OthelloState(black, white, Player.BLACK, consecutivePasses);
        assertThat(OthelloRules.legalMoveMask(state)).as("Black must have no legal move").isZero();
        OthelloState whiteToMove = new OthelloState(black, white, Player.WHITE, 0);
        assertThat(OthelloRules.legalMoveMask(whiteToMove)).as("White must have a legal move").isNotZero();
        return state;
    }

    @Test
    void aPlayerWithZeroLegalMovesMayPass() {
        OthelloState state = blackHasNoMoveWhiteDoes(0);

        OthelloState next = rules.applyMove(state, OthelloMove.pass());

        assertThat(next.black()).isEqualTo(state.black());
        assertThat(next.white()).isEqualTo(state.white());
        assertThat(next.toMove()).isEqualTo(Player.WHITE);
        assertThat(next.consecutivePasses()).isEqualTo(1);
    }

    @Test
    void consecutivePassesAccumulateAcrossSuccessivePasses() {
        OthelloState state = blackHasNoMoveWhiteDoes(1);

        OthelloState next = rules.applyMove(state, OthelloMove.pass());

        assertThat(next.consecutivePasses()).isEqualTo(2);
    }

    @Test
    void aPlayerWithALegalMoveMayNotPass() {
        // Black has four legal openings, so passing is illegal.
        OthelloState start = OthelloState.initial();
        assertThat(OthelloRules.legalMoveMask(start)).isNotZero();

        assertThatThrownBy(() -> rules.applyMove(start, OthelloMove.pass()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("illegal pass");
    }

    @Test
    void getLegalMovesIsEmptyExactlyWhenThePlayerMustPass() {
        OthelloState mustPass = blackHasNoMoveWhiteDoes(0);
        assertThat(rules.getLegalMoves(mustPass)).isEmpty();

        OthelloState canMove = OthelloState.initial();
        assertThat(rules.getLegalMoves(canMove)).isNotEmpty();
    }

    @Test
    void theOpponentCanMoveAfterAForcedPass() {
        OthelloState afterPass = rules.applyMove(blackHasNoMoveWhiteDoes(0), OthelloMove.pass());
        assertThat(afterPass.toMove()).isEqualTo(Player.WHITE);

        long whiteMoves = OthelloRules.legalMoveMask(afterPass);
        assertThat(whiteMoves).isNotZero();
        int sq = Long.numberOfTrailingZeros(whiteMoves);

        OthelloState afterMove = rules.applyMove(afterPass, OthelloMove.at(sq));
        // A placement breaks the sequence of passes.
        assertThat(afterMove.consecutivePasses()).isZero();
        assertThat(afterMove.toMove()).isEqualTo(Player.BLACK);
    }

    @Test
    void aPlacementResetsAnAccumulatedPassCounter() {
        OthelloState withPass = new OthelloState(
                OthelloState.initial().black(), OthelloState.initial().white(), Player.BLACK, 1);

        OthelloState next = rules.applyMove(withPass, OthelloMove.at(19)); // Black plays d3

        assertThat(next.consecutivePasses()).isZero();
    }
}
