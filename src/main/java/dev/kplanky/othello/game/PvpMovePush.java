package dev.kplanky.othello.game;

import dev.kplanky.othello.game.dto.GameStateResponse;
import java.util.UUID;

/** The opponent's view of a committed PvP move and whether it ended the game. */
public record PvpMovePush(UUID opponentId, GameStateResponse opponentState, boolean terminal) {}
