package dev.kplanky.othello.game.dto;

import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.domain.BotSide;
import jakarta.validation.constraints.NotNull;

/**
 * Creates a practice game with the bot playing {@code BLACK} or {@code WHITE}. Matchmaking creates
 * PvP games separately.
 */
public record CreateGameRequest(
        @NotNull BotDifficulty difficulty, @NotNull BotSide botSide) {}
