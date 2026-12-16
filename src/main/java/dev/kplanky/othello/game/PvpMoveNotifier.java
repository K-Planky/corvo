package dev.kplanky.othello.game;

import java.util.UUID;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.stereotype.Service;

/**
 * Broadcasts a committed PvP move, then sends either a private turn notification to the opponent or
 * a final result to the game topic.
 */
@Service
public class PvpMoveNotifier {

    private final GameService gameService;
    private final GameEventPublisher publisher;

    public PvpMoveNotifier(GameService gameService, GameEventPublisher publisher) {
        this.gameService = gameService;
        this.publisher = publisher;
    }

    /** The listener runs synchronously after commit. */
    @TransactionalEventListener
    public void onPvpMove(PvpMoveApplied event) {
        notifyOpponent(event.gameId(), event.moverId());
    }

    /** Package-visible so tests can drive the push deterministically. */
    void notifyOpponent(UUID gameId, UUID moverId) {
        gameService.planPvpPush(gameId, moverId).ifPresent(push -> {
            publisher.moveMade(gameId, push.opponentState());
            if (push.terminal()) {
                publisher.gameOver(gameId, push.opponentState());
            } else {
                publisher.yourTurn(push.opponentId(), push.opponentState());
            }
        });
    }
}
