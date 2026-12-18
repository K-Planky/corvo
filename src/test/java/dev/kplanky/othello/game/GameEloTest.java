package dev.kplanky.othello.game;

import static org.assertj.core.api.Assertions.assertThat;

import dev.kplanky.othello.TestcontainersConfiguration;
import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.domain.BotSide;
import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.GameStatus;
import dev.kplanky.othello.domain.PvpMode;
import dev.kplanky.othello.domain.User;
import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.othello.OthelloMove;
import dev.kplanky.othello.engine.othello.OthelloState;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.repository.MoveRepository;
import dev.kplanky.othello.repository.RatingHistoryRepository;
import dev.kplanky.othello.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Only Ranked games change Elo, rating history or competitive totals.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class GameEloTest {

    @Autowired
    GameService gameService;

    @Autowired
    GameRepository games;

    @Autowired
    MoveRepository moves;

    @Autowired
    UserRepository users;

    @Autowired
    RatingHistoryRepository ratings;

    @Autowired
    GameRules<OthelloState, OthelloMove> rules;

    @Autowired
    GameStateMapper mapper;

    private UUID humanId;

    @BeforeEach
    void setUp() {
        ratings.deleteAll();
        moves.deleteAll();
        games.deleteAll();
        users.deleteAll();
        humanId = users.save(new User("human", "hash")).getId();
    }

    @Test
    void terminalVsAiGameIsUnratedAndRecordsNothing() {
        // Human plays Black (bot White) so we can drive both sides deterministically via applyMove.
        UUID gameId = gameService.createVsAiGame(humanId, BotDifficulty.MEDIUM, BotSide.WHITE).id();

        Game game = playToTerminal(gameId);

        // The game really finished (status set), but it's practice, nothing competitive was recorded.
        assertThat(game.getStatus()).isNotEqualTo(GameStatus.IN_PROGRESS);

        // Elo unchanged from the starting value; no rating history written.
        User human = users.findById(humanId).orElseThrow();
        assertThat(human.getEloRating()).isEqualTo(1200);
        assertThat(ratings.findAll()).isEmpty();

        // W/L/D and games-played untouched, a bot game leaves no record.
        assertThat(human.getGamesPlayed()).isZero();
        assertThat(human.getWins()).isZero();
        assertThat(human.getLosses()).isZero();
        assertThat(human.getDraws()).isZero();
    }

    @Test
    void quickPlayBetweenAccountsLeavesExistingRankedResultsIntact() {
        UUID rival = users.save(new User("rival", "hash")).getId();
        UUID ranked = gameService.createPvpGame(humanId, rival, PvpMode.RANKED);
        gameService.forfeitDisconnected(ranked, rival).orElseThrow();

        UUID quick = gameService.createPvpGame(humanId, rival, PvpMode.QUICK_PLAY);
        Game played = playToTerminal(quick);
        assertThat(played.getPvpMode()).isEqualTo(PvpMode.QUICK_PLAY);
        assertThat(played.getStatus()).isNotEqualTo(GameStatus.IN_PROGRESS);
        assertThat(users.findById(humanId).orElseThrow().getEloRating()).isEqualTo(1216);
        assertThat(users.findById(rival).orElseThrow().getEloRating()).isEqualTo(1184);
        assertThat(users.findAll()).allSatisfy(user -> assertThat(user.getGamesPlayed()).isOne());
        assertThat(ratings.findAll()).hasSize(2)
                .allSatisfy(entry -> assertThat(entry.getGameId()).isEqualTo(ranked));
    }

    @Test
    void quickPlayForfeitsAwardTheOpponentAWinWithoutUpdatingEitherRecord() {
        UUID guest = users.save(User.guest()).getId();
        UUID disconnected = gameService.createPvpGame(humanId, guest, PvpMode.QUICK_PLAY);
        assertThat(gameService.forfeitDisconnected(disconnected, guest).orElseThrow().winnerId())
                .isEqualTo(humanId);

        UUID expired = gameService.createPvpGame(humanId, guest, PvpMode.QUICK_PLAY);
        Game game = games.findById(expired).orElseThrow();
        game.setTurnStartedAt(Instant.now().minusSeconds(3600));
        games.save(game);
        assertThat(gameService.forfeitExpiredTurn(expired).orElseThrow().winnerId())
                .isEqualTo(game.getWhitePlayerId());
        assertThat(users.findAll()).allSatisfy(user -> {
            assertThat(user.getEloRating()).isEqualTo(1200);
            assertThat(user.getGamesPlayed()).isZero();
        });
        assertThat(ratings.count()).isZero();
        assertThat(users.findLeaderboard()).isEmpty();
    }

    /** Drives both sides with the first legal move (pass only when forced) until the game ends. */
    private Game playToTerminal(UUID gameId) {
        Game game = games.findById(gameId).orElseThrow();
        int guard = 0;
        while (game.getStatus() == GameStatus.IN_PROGRESS) {
            List<OthelloMove> legal = rules.getLegalMoves(mapper.toState(game));
            gameService.applyMove(gameId, legal.isEmpty() ? OthelloMove.pass() : legal.get(0));
            game = games.findById(gameId).orElseThrow();
            assertThat(++guard).isLessThan(200);
        }
        return game;
    }
}
