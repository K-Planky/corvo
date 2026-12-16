package dev.kplanky.othello.game;

import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.engine.othello.OthelloState;
import org.springframework.stereotype.Component;

/**
 * Maps the stored bitboards, turn and consecutive passes to and from an immutable
 * {@link OthelloState}. Resuming a game requires no replay.
 */
@Component
public class GameStateMapper {

    /** Copies the position carried by {@code state} (board, side to move, pass count) onto {@code game}. */
    public void writeState(Game game, OthelloState state) {
        game.setBoardBlack(state.black());
        game.setBoardWhite(state.white());
        game.setCurrentTurn(state.toMove());
        game.setConsecutivePasses(state.consecutivePasses());
    }

    /** Rebuilds the engine state from {@code game}'s stored snapshot. */
    public OthelloState toState(Game game) {
        return new OthelloState(
                game.getBoardBlack(),
                game.getBoardWhite(),
                game.getCurrentTurn(),
                game.getConsecutivePasses());
    }
}
