package dev.kplanky.othello.matchmaking;

import dev.kplanky.othello.domain.PvpMode;
import dev.kplanky.othello.game.GameEventPublisher;
import dev.kplanky.othello.game.GameService;
import dev.kplanky.othello.matchmaking.dto.MatchmakingStatusResponse;
import dev.kplanky.othello.repository.UserRepository;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Pairs distinct players in arrival order and sends each a {@code MATCH_FOUND} notification. The
 * queue and STOMP broker both live in memory, so matchmaking assumes one server instance.
 */
@Service
public class MatchmakingService {

    /** The second arrival pairs immediately, so at most one player can be waiting per mode. */
    private final Map<PvpMode, UUID> waiting = new EnumMap<>(PvpMode.class);

    private final GameService gameService;
    private final GameEventPublisher events;
    private final UserRepository users;

    public MatchmakingService(GameService gameService, GameEventPublisher events, UserRepository users) {
        this.gameService = gameService;
        this.events = events;
        this.users = users;
    }

    /**
     * Check eligibility before touching either queue. A player can wait in only one mode, even
     * across tabs. Keep database work and notifications outside the queue lock.
     */
    public MatchmakingStatusResponse join(UUID userId, PvpMode mode) {
        if (mode == PvpMode.RANKED && !users.existsByIdAndUsernameIsNotNull(userId)) {
            throw new RankedAccountRequiredException();
        }
        UUID opponent;
        synchronized (waiting) {
            waiting.values().remove(userId);
            opponent = waiting.remove(mode);
            if (opponent == null) {
                waiting.put(mode, userId);
                return MatchmakingStatusResponse.queued();
            }
        }

        UUID gameId = gameService.createPvpGame(opponent, userId, mode);
        // Each player needs their own legal moves from the committed game.
        events.matchFound(opponent, gameService.getGameState(gameId, opponent));
        events.matchFound(userId, gameService.getGameState(gameId, userId));
        return MatchmakingStatusResponse.matched(gameId);
    }

    /** Removes {@code userId} from the queue if present; a no-op otherwise. */
    public void leave(UUID userId) {
        synchronized (waiting) {
            waiting.values().remove(userId);
        }
    }

    /** Reset the shared queue between tests that reuse the Spring context. */
    void clear() {
        synchronized (waiting) {
            waiting.clear();
        }
    }
}
