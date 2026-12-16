package dev.kplanky.othello.game.dto;

import dev.kplanky.othello.domain.Move;
import dev.kplanky.othello.engine.Player;

/**
 * A placement records its square (0–63) and a mask of flipped discs. A pass has a null position and
 * a zero mask.
 */
public record MoveResponse(int moveNumber, Player player, Integer position, boolean pass, long flippedMask) {

    public static MoveResponse from(Move move) {
        Integer position = move.getPosition() == null ? null : move.getPosition().intValue();
        return new MoveResponse(
                move.getMoveNumber(), move.getPlayer(), position, move.isPass(), move.getFlippedMask());
    }
}
