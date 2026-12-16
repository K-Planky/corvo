package dev.kplanky.othello.game;

import dev.kplanky.othello.repository.GameRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Checks active PvP clocks on the server. Each candidate is reloaded in its own transaction so a
 * concurrent move can invalidate a timeout without affecting other games.
 */
@Service
public class TurnClockService {

    private static final Logger log = LoggerFactory.getLogger(TurnClockService.class);

    private final GameRepository games;
    private final GameService gameService;
    private final GameEventPublisher publisher;

    public TurnClockService(GameRepository games, GameService gameService, GameEventPublisher publisher) {
        this.games = games;
        this.gameService = gameService;
        this.publisher = publisher;
    }

    /** Broadcast only forfeits that committed successfully. */
    public void sweep() {
        for (UUID gameId : games.findActiveClockedPvpGameIds()) {
            try {
                gameService.forfeitExpiredTurn(gameId)
                        .ifPresent(state -> publisher.gameOver(gameId, state));
            } catch (OptimisticLockingFailureException e) {
                // A move committed between the candidate scan and the forfeit write, resetting the
                // clock, no forfeit is owed. Expected under real PvP; the game continues untouched.
                log.debug("turn-clock forfeit for game {} lost a race with a move; skipping", gameId);
            } catch (RuntimeException e) {
                // Never let one game's failure stop the others from being checked this tick.
                log.warn("turn-clock sweep failed for game {}; skipping", gameId, e);
            }
        }
    }
}
