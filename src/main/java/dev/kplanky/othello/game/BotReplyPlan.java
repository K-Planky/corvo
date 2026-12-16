package dev.kplanky.othello.game;

import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.engine.othello.OthelloState;
import dev.kplanky.othello.game.dto.GameStateResponse;

/**
 * A snapshot of the bot's next action. {@link GameService#planBotReply} finishes its read
 * transaction before {@link AiReplyService} starts searching, freeing the database connection.
 */
public sealed interface BotReplyPlan
        permits BotReplyPlan.GameOver, BotReplyPlan.Reply, BotReplyPlan.Nothing {

    /** The human move ended the game. Publish the result without searching. */
    record GameOver(GameStateResponse state) implements BotReplyPlan {}

    /** Search this position and apply the chosen move. */
    record Reply(OthelloState state, BotDifficulty difficulty) implements BotReplyPlan {}

    /** No reply is due, for example if another worker already moved. */
    record Nothing() implements BotReplyPlan {}
}
