package dev.kplanky.othello.game;

import dev.kplanky.othello.config.PvpDisconnectProperties;
import dev.kplanky.othello.domain.GameStatus;
import dev.kplanky.othello.game.dto.GameStateResponse;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.ws.PresenceRegistry;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Tracks reconnect deadlines for live PvP games in this server instance. Reconnecting cancels the
 * pending forfeit. If the deadline expires while the player is offline, their opponent earns a
 * rated win.
 *
 * <p>The turn clock keeps running during the grace period. Both sweeps check that the game is still
 * active, and optimistic locking prevents competing outcomes from committing.
 */
@Service
public class DisconnectPolicyService {

    private static final Logger log = LoggerFactory.getLogger(DisconnectPolicyService.class);

    private final GameRepository games;
    private final GameService gameService;
    private final GameEventPublisher publisher;
    private final PresenceRegistry presence;
    private final PvpDisconnectProperties properties;

    /** One pending disconnect per game. */
    private final ConcurrentHashMap<UUID, Pending> pending = new ConcurrentHashMap<>();

    private record Pending(UUID userId, Instant deadline) {}

    public DisconnectPolicyService(
            GameRepository games,
            GameService gameService,
            GameEventPublisher publisher,
            PresenceRegistry presence,
            PvpDisconnectProperties properties) {
        this.games = games;
        this.gameService = gameService;
        this.publisher = publisher;
        this.presence = presence;
        this.properties = properties;
    }

    /**
     * Start a grace period for each active match. If both players disconnect, the second deadline
     * replaces the first. The last player to leave can therefore forfeit to an offline opponent.
     */
    public void onUserOffline(UUID userId) {
        Instant deadline = Instant.now().plusMillis(properties.graceMs());
        for (UUID gameId : games.findActivePvpGameIdsForUser(userId)) {
            pending.put(gameId, new Pending(userId, deadline));
            liveState(gameId).ifPresent(state -> publisher.opponentDisconnected(gameId, state));
        }
    }

    /** Cancel this player's pending forfeits and notify the other participants. */
    public void onUserOnline(UUID userId) {
        pending.forEach((gameId, p) -> {
            if (p.userId().equals(userId) && pending.remove(gameId, p)) {
                liveState(gameId).ifPresent(state -> publisher.opponentReconnected(gameId, state));
            }
        });
    }

    /**
     * Claim each expired deadline with an atomic remove so a reconnect or concurrent sweep cannot
     * resolve the same deadline twice. Handle failures per game so other matches still get checked.
     */
    public void sweep() {
        sweep(Instant.now());
    }

    /** An explicit time lets tests advance past the deadline without sleeping. */
    void sweep(Instant now) {
        pending.forEach((gameId, p) -> {
            if (now.isBefore(p.deadline()) || !pending.remove(gameId, p)) {
                return; // still within grace, or another thread already claimed this one
            }
            if (presence.isOnline(p.userId())) {
                // A reconnect can race with the claim above. Since we removed the entry, we also
                // owe the opponent a reconnect notice.
                liveState(gameId).ifPresent(state -> publisher.opponentReconnected(gameId, state));
                return;
            }
            try {
                gameService.forfeitDisconnected(gameId, p.userId())
                        .ifPresent(state -> publisher.gameOver(gameId, state));
            } catch (OptimisticLockingFailureException e) {
                // A concurrent update won the optimistic lock.
                log.debug("disconnect forfeit for game {} lost a race with a move; skipping", gameId);
            } catch (RuntimeException e) {
                // Never let one game's failure stop the others from being resolved this tick.
                log.warn("disconnect sweep failed for game {}; skipping", gameId, e);
            }
        });
    }

    /** Current state of {@code gameId} if it is still live, the view carried by a presence push. */
    private Optional<GameStateResponse> liveState(UUID gameId) {
        try {
            GameStateResponse state = gameService.getGameState(gameId, null);
            return state.status() == GameStatus.IN_PROGRESS ? Optional.of(state) : Optional.empty();
        } catch (GameNotFoundException e) {
            return Optional.empty();
        }
    }
}
