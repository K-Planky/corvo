package dev.kplanky.othello.game;

import static org.assertj.core.api.Assertions.assertThat;

import dev.kplanky.othello.TestcontainersConfiguration;
import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.OpponentType;
import dev.kplanky.othello.domain.User;
import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.othello.OthelloMove;
import dev.kplanky.othello.engine.othello.OthelloState;
import dev.kplanky.othello.game.dto.GameStateResponse;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.repository.MoveRepository;
import dev.kplanky.othello.repository.RatingHistoryRepository;
import dev.kplanky.othello.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Submit two moves for the same player and turn in separate transactions. Both writers claim the
 * same move number, so either the unique index or the version check can reject the second write.
 * Both failures must produce HTTP 409 and leave exactly one committed move.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PvpConcurrentMoveTest {

    @Autowired
    GameService gameService;

    @Autowired
    GameRepository games;

    @Autowired
    MoveRepository moves;

    @Autowired
    RatingHistoryRepository ratings;

    @Autowired
    UserRepository users;

    @Autowired
    GameRules<OthelloState, OthelloMove> rules;

    @Autowired
    GameStateMapper mapper;

    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    JdbcTemplate jdbc;

    private TransactionTemplate tx;
    private UUID blackId;
    private UUID gameId;

    @BeforeEach
    void setUp() {
        moves.deleteAll();
        ratings.deleteAll();
        games.deleteAll();
        users.deleteAll();
        tx = new TransactionTemplate(txManager);

        blackId = users.save(new User("black", "hash")).getId();
        UUID whiteId = users.save(new User("white", "hash")).getId();

        Game game = new Game();
        game.setOpponentType(OpponentType.HUMAN_VS_HUMAN);
        game.setBlackPlayerId(blackId);
        game.setWhitePlayerId(whiteId);
        mapper.writeState(game, OthelloState.initial()); // Black to move, opening position
        gameId = games.save(game).getId();
    }

    @Test
    void twoSimultaneousSubmissionsResolveAsOneSuccessAndOne409WithBoardIntact() throws Exception {
        // Both opening moves are legal for Black, so the first conflict occurs at the database
        // write.
        List<OthelloMove> legal = rules.getLegalMoves(OthelloState.initial());
        OthelloMove moveA = legal.get(0);
        OthelloMove moveB = legal.get(1);
        long boardA_black = rules.applyMove(OthelloState.initial(), moveA).black();
        long boardB_black = rules.applyMove(OthelloState.initial(), moveB).black();

        CountDownLatch blockerHasLock = new CountDownLatch(1);
        CountDownLatch blockerMayRelease = new CountDownLatch(1);

        // Lock the game row without changing its version. Both submissions can read the original
        // position but must wait for the lock to write.
        Thread blocker = new Thread(() -> tx.executeWithoutResult(s -> {
            jdbc.queryForObject("select 1 from games where id = ? for update", Integer.class, gameId);
            blockerHasLock.countDown();
            await(blockerMayRelease);
        }));
        blocker.start();
        await(blockerHasLock);

        AtomicReference<GameStateResponse> success = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread racerA = submitter(moveA, success, failure);
        Thread racerB = submitter(moveB, success, failure);
        racerA.start();
        racerB.start();

        // Release the lock only after both submissions have reached their writes.
        awaitBlockedBackends(2);
        blockerMayRelease.countDown();

        blocker.join();
        racerA.join();
        racerB.join();

        // Exactly one 200 and one 409.
        assertThat(success.get()).as("one submission succeeds").isNotNull();
        assertThat(failure.get()).as("the other loses with 409").isInstanceOf(ConcurrentMoveException.class);

        // Only the winning move should appear in the snapshot.
        Game finalState = games.findById(gameId).orElseThrow();
        assertThat(finalState.getMoveCount()).isEqualTo(1);
        assertThat(moves.findByGameIdOrderByMoveNumberAsc(gameId)).hasSize(1);
        assertThat(finalState.getBoardBlack())
                .isEqualTo(success.get().boardBlack())
                .isIn(boardA_black, boardB_black);
    }

    /** A thread that submits {@code move} as Black, recording either the response or the thrown error. */
    private Thread submitter(
            OthelloMove move, AtomicReference<GameStateResponse> success, AtomicReference<Throwable> failure) {
        return new Thread(() -> {
            try {
                GameStateResponse response = gameService.submitMove(gameId, blackId, move);
                success.set(response);
            } catch (Throwable t) {
                failure.set(t);
            }
        });
    }

    /**
     * Wait for both writers to block at flush. The connection holding the row lock is idle in its
     * transaction and does not count as a waiting writer.
     */
    private void awaitBlockedBackends(int n) {
        for (int i = 0; i < 200; i++) {
            Long blocked = jdbc.queryForObject(
                    "select count(*) from pg_stat_activity where state = 'active' "
                            + "and wait_event_type = 'Lock'",
                    Long.class);
            if (blocked != null && blocked >= n) {
                return;
            }
            sleep(25);
        }
        throw new AssertionError("racers never both blocked on the game row lock");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new AssertionError("timed out waiting on latch");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(e);
        }
    }
}
