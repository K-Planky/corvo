package dev.kplanky.othello.game;

import dev.kplanky.othello.game.dto.GameEvent;
import dev.kplanky.othello.game.dto.GameStateResponse;
import java.util.UUID;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Broadcasts moves, results and presence changes to the game's participants. Turn and match
 * notifications go to the individual player's {@code /user/queue/notifications} subscription.
 */
@Component
public class GameEventPublisher {

    private static final String GAME_TOPIC = "/topic/games/";

    private final SimpMessagingTemplate broker;

    public GameEventPublisher(SimpMessagingTemplate broker) {
        this.broker = broker;
    }

    public void moveMade(UUID gameId, GameStateResponse state) {
        broker.convertAndSend(GAME_TOPIC + gameId, GameEvent.moveMade(state));
    }

    public void gameOver(UUID gameId, GameStateResponse state) {
        broker.convertAndSend(GAME_TOPIC + gameId, GameEvent.gameOver(state));
    }

    /** The grace period has started. The board and turn clock remain active. */
    public void opponentDisconnected(UUID gameId, GameStateResponse state) {
        broker.convertAndSend(GAME_TOPIC + gameId, GameEvent.opponentDisconnected(state));
    }

    /** The disconnected player returned before forfeiting. */
    public void opponentReconnected(UUID gameId, GameStateResponse state) {
        broker.convertAndSend(GAME_TOPIC + gameId, GameEvent.opponentReconnected(state));
    }

    /** Sends the new position with the recipient's legal moves. */
    public void yourTurn(UUID userId, GameStateResponse state) {
        broker.convertAndSendToUser(userId.toString(), "/queue/notifications", GameEvent.yourTurn(state));
    }

    /** Sends each matched player their own view of the newly created game. */
    public void matchFound(UUID userId, GameStateResponse state) {
        broker.convertAndSendToUser(userId.toString(), "/queue/notifications", GameEvent.matchFound(state));
    }
}
