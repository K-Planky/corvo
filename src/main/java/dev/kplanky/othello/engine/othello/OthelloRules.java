package dev.kplanky.othello.engine.othello;

import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.LongUnaryOperator;

/** Implements {@link GameRules} using bitboards for move generation and captures. */
public class OthelloRules implements GameRules<OthelloState, OthelloMove> {

    @Override
    public OthelloState initialState() {
        return OthelloState.initial();
    }

    @Override
    public Player currentPlayer(OthelloState state) {
        return state.toMove();
    }

    @Override
    public List<OthelloMove> getLegalMoves(OthelloState state) {
        long mask = legalMoveMask(state);
        List<OthelloMove> moves = new ArrayList<>(Long.bitCount(mask));
        while (mask != 0L) {
            int square = Long.numberOfTrailingZeros(mask);
            moves.add(OthelloMove.at(square));
            mask &= mask - 1; // clear the lowest set bit
        }
        return moves;
    }

    /**
     * Finds legal placements by extending each of the mover's discs across a continuous line of
     * opposing discs. The first empty square beyond such a line brackets it.
     */
    static long legalMoveMask(OthelloState state) {
        long mine = state.discs(state.toMove());
        long theirs = state.discs(state.toMove().opponent());
        return legalMoveMask(mine, theirs, ~state.occupied());
    }

    /**
     * The evaluator uses this overload to measure either player's mobility without building a new
     * {@link OthelloState} or changing the side to move.
     */
    static long legalMoveMask(long mine, long theirs, long empty) {
        long moves = 0L;
        for (LongUnaryOperator shift : Bitboards.DIRECTIONS) {
            // Opponent discs directly adjacent to one of ours, then extend along the run.
            long run = shift.applyAsLong(mine) & theirs;
            for (int i = 0; i < 5; i++) { // a run spans at most 6 opponent discs in a line of 8
                run |= shift.applyAsLong(run) & theirs;
            }
            // An empty square just past the run brackets it: a legal move.
            moves |= shift.applyAsLong(run) & empty;
        }
        return moves;
    }

    @Override
    public OthelloState applyMove(OthelloState state, OthelloMove move) {
        if (move.isPass()) {
            // Passing is mandatory exactly when no placement is available.
            if (legalMoveMask(state) != 0L) {
                throw new IllegalArgumentException("illegal pass: the side to move has a legal move");
            }
            return new OthelloState(
                    state.black(), state.white(), state.toMove().opponent(), state.consecutivePasses() + 1);
        }
        int square = move.square();
        if ((state.occupied() & OthelloState.bit(square)) != 0L) {
            throw new IllegalArgumentException("illegal move: square " + square + " is occupied");
        }
        long flipped = flips(state, square);
        if (flipped == 0L) {
            throw new IllegalArgumentException("illegal move: square " + square + " brackets nothing");
        }

        Player mover = state.toMove();
        long placed = OthelloState.bit(square);
        long mine = state.discs(mover) | placed | flipped;
        long theirs = state.discs(mover.opponent()) & ~flipped;
        long black = mover == Player.BLACK ? mine : theirs;
        long white = mover == Player.BLACK ? theirs : mine;
        // A placement breaks any sequence of passes.
        return new OthelloState(black, white, mover.opponent(), 0);
    }

    /**
     * Route forced passes through {@link #applyMove} so all callers use the same legality check.
     */
    @Override
    public OthelloState pass(OthelloState state) {
        return applyMove(state, OthelloMove.pass());
    }

    /**
     * Returns the opponent discs captured by playing on {@code square}. In each direction, a line
     * of adjacent opposing discs flips only if it ends at a friendly disc. Zero means no captures.
     */
    static long flips(OthelloState state, int square) {
        long mine = state.discs(state.toMove());
        long theirs = state.discs(state.toMove().opponent());
        long placed = OthelloState.bit(square);

        long captured = 0L;
        for (LongUnaryOperator shift : Bitboards.DIRECTIONS) {
            long run = shift.applyAsLong(placed) & theirs;
            for (int i = 0; i < 5; i++) { // a run spans at most 6 opponent discs in a line of 8
                run |= shift.applyAsLong(run) & theirs;
            }
            // The run flips only if the square just past its far end holds one of our discs.
            if ((shift.applyAsLong(run) & mine) != 0L) {
                captured |= run;
            }
        }
        return captured;
    }

    /** Every square occupied, all 64 bits set. */
    private static final long FULL_BOARD = -1L;

    /**
     * A full board or two consecutive passes end the game. A player with no discs still follows the
     * normal pass rule on a partially filled board.
     */
    @Override
    public boolean isTerminal(OthelloState state) {
        return state.consecutivePasses() >= 2 || state.occupied() == FULL_BOARD;
    }

    /**
     * Returns the side with more discs at game end. An empty result means a draw or a game still in
     * progress.
     */
    @Override
    public Optional<Player> winner(OthelloState state) {
        if (!isTerminal(state)) {
            return Optional.empty();
        }
        int black = state.count(Player.BLACK);
        int white = state.count(Player.WHITE);
        if (black > white) {
            return Optional.of(Player.BLACK);
        }
        if (white > black) {
            return Optional.of(Player.WHITE);
        }
        return Optional.empty(); // equal disc counts ⇒ draw
    }
}
