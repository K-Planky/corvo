package dev.kplanky.othello.game;

import dev.kplanky.othello.domain.GameStatus;
import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.othello.OthelloMove;
import dev.kplanky.othello.engine.othello.OthelloState;
import dev.kplanky.othello.game.dto.GameStateResponse;
import java.util.List;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Handles committed moves in practice games. The worker reads a snapshot, searches outside the
 * transaction, then applies the reply in a new transaction before publishing the result.
 */
@Service
public class AiReplyService {

    private final GameService gameService;
    private final BotEngine botEngine;
    private final GameRules<OthelloState, OthelloMove> rules;
    private final GameEventPublisher publisher;

    public AiReplyService(
            GameService gameService,
            BotEngine botEngine,
            GameRules<OthelloState, OthelloMove> rules,
            GameEventPublisher publisher) {
        this.gameService = gameService;
        this.botEngine = botEngine;
        this.rules = rules;
        this.publisher = publisher;
    }

    /** Wait for commit so the worker sees the new position and skips rolled-back moves. */
    @Async("botExecutor")
    @TransactionalEventListener
    public void onAiReplyRequested(AiReplyRequested event) {
        reply(event.gameId(), event.humanId());
    }

    /**
     * If the human move ended the game, publish only the result. Otherwise the bot plays or passes
     * and the worker publishes the new position.
     */
    void reply(java.util.UUID gameId, java.util.UUID humanId) {
        switch (gameService.planBotReply(gameId, humanId)) {
            case BotReplyPlan.GameOver(GameStateResponse state) -> publisher.gameOver(gameId, state);
            case BotReplyPlan.Reply(OthelloState state, var difficulty) -> {
                List<OthelloMove> legal = rules.getLegalMoves(state);
                OthelloMove move =
                        legal.isEmpty() ? OthelloMove.pass() : botEngine.asyncSearchFor(difficulty).bestMove(state);
                gameService.applyBotReply(gameId, move, humanId).ifPresent(after -> {
                    publisher.moveMade(gameId, after);
                    if (after.status() != GameStatus.IN_PROGRESS) {
                        publisher.gameOver(gameId, after);
                    } else {
                        publisher.yourTurn(humanId, after);
                    }
                });
            }
            case BotReplyPlan.Nothing() -> {
                // The game no longer needs a reply.
            }
        }
    }
}
