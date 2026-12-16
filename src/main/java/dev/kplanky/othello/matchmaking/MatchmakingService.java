package dev.kplanky.othello.matchmaking;

import dev.kplanky.othello.game.GameEventPublisher;
import dev.kplanky.othello.game.GameService;
import dev.kplanky.othello.matchmaking.dto.MatchmakingStatusResponse;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Pairs distinct players in arrival order and sends each a {@code MATCH_FOUND} notification. The
 * queue and STOMP broker both live in memory, so matchmaking assumes one server instance.
 */
@Service
public class MatchmakingService {

    /** Preserve arrival order and reject duplicate entries under {@link #lock}. */
    private final Set<UUID> queue = new LinkedHashSet<>();

    private final Object lock = new Object();

    private final GameService gameService;
    private final GameEventPublisher events;

    public MatchmakingService(GameService gameService, GameEventPublisher events) {
        this.gameService = gameService;
        this.events = events;
    }

    /**
     * Rejoining preserves the player's place in line. Release the queue lock before creating the
     * game or notifying either player so database and broker calls cannot block other joins.
     */
    public MatchmakingStatusResponse join(UUID userId) {
        UUID opponent;
        synchronized (lock) {
            if (queue.contains(userId)) {
                return MatchmakingStatusResponse.queued(); // already waiting, no self-pair
            }
            opponent = pollFirst();
            if (opponent == null) {
                queue.add(userId);
                return MatchmakingStatusResponse.queued();
            }
        }

        UUID gameId = gameService.createPvpGame(opponent, userId);
        // Each player needs their own legal moves from the committed game.
        events.matchFound(opponent, gameService.getGameState(gameId, opponent));
        events.matchFound(userId, gameService.getGameState(gameId, userId));
        return MatchmakingStatusResponse.matched(gameId);
    }

    /** Removes {@code userId} from the queue if present; a no-op otherwise. */
    public void leave(UUID userId) {
        synchronized (lock) {
            queue.remove(userId);
        }
    }

    /** Reset the shared queue between tests that reuse the Spring context. */
    void clear() {
        synchronized (lock) {
            queue.clear();
        }
    }

    /** Removes and returns the longest-waiting queued player, or {@code null} if the queue is empty. */
    private UUID pollFirst() {
        Iterator<UUID> it = queue.iterator();
        if (!it.hasNext()) {
            return null;
        }
        UUID first = it.next();
        it.remove();
        return first;
    }
}
