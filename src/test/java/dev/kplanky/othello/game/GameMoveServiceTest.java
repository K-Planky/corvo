package dev.kplanky.othello.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.kplanky.othello.TestcontainersConfiguration;
import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.domain.BotSide;
import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.GameStatus;
import dev.kplanky.othello.domain.Move;
import dev.kplanky.othello.domain.User;
import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.Player;
import dev.kplanky.othello.engine.othello.OthelloMove;
import dev.kplanky.othello.engine.othello.OthelloState;
import dev.kplanky.othello.game.dto.GameStateResponse;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.repository.MoveRepository;
import dev.kplanky.othello.repository.RatingHistoryRepository;
import dev.kplanky.othello.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Checks that a single move updates the board, move history and move count together, including the
 * final result when play ends.
 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class GameMoveServiceTest {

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

    private UUID humanId;

    @BeforeEach
    void setUp() {
        moves.deleteAll();
        ratings.deleteAll();
        games.deleteAll();
        users.deleteAll();
        humanId = users.save(new User("human", "hash")).getId();
    }

    @Test
    void appliesLegalMoveConsistentlyWithinOneTransaction() {
        // With the bot playing White, Black starts on the untouched opening board.
        UUID gameId = gameService.createVsAiGame(humanId, BotDifficulty.EASY, BotSide.WHITE).id();
        OthelloState initial = OthelloState.initial();
        OthelloMove move = rules.getLegalMoves(initial).get(0);

        GameStateResponse response = gameService.applyMove(gameId, move);

        Game stored = games.findById(gameId).orElseThrow();
        assertThat(stored.getMoveCount()).isEqualTo(1);
        assertThat(stored.getCurrentTurn()).isEqualTo(Player.WHITE);
        assertThat(stored.getStatus()).isEqualTo(GameStatus.IN_PROGRESS);

        OthelloState expected = rules.applyMove(initial, move);
        assertThat(stored.getBoardBlack()).isEqualTo(expected.black());
        assertThat(stored.getBoardWhite()).isEqualTo(expected.white());
        assertThat(response.moveCount()).isEqualTo(1);
        assertThat(response.currentTurn()).isEqualTo(Player.WHITE);

        List<Move> history = moves.findByGameIdOrderByMoveNumberAsc(gameId);
        assertThat(history).hasSize(1);
        Move recorded = history.get(0);
        assertThat(recorded.getMoveNumber()).isEqualTo(1);
        assertThat(recorded.getPlayer()).isEqualTo(Player.BLACK);
        assertThat(recorded.isPass()).isFalse();
        assertThat(recorded.getPosition().intValue()).isEqualTo(move.square());
        // Board ≡ move list: initial black, plus the placed square, plus the flips, equals the store.
        assertThat(initial.black() | OthelloState.bit(move.square()) | recorded.getFlippedMask())
                .isEqualTo(stored.getBoardBlack());
    }

    @Test
    void playingVsAiToTerminalResolvesOutcomeButRecordsNoCompetitiveResult() {
        UUID gameId = gameService.createVsAiGame(humanId, BotDifficulty.EASY, BotSide.WHITE).id();

        // Drive both sides deterministically (first legal move; pass only when forced) through the
        // same service primitive until the game ends.
        Game game = games.findById(gameId).orElseThrow();
        int guard = 0;
        while (game.getStatus() == GameStatus.IN_PROGRESS) {
            List<OthelloMove> legal = rules.getLegalMoves(mapper.toState(game));
            gameService.applyMove(gameId, legal.isEmpty() ? OthelloMove.pass() : legal.get(0));
            game = games.findById(gameId).orElseThrow();
            assertThat(++guard).isLessThan(200);
        }

        // status matches the disc winner.
        Optional<Player> winner = rules.winner(mapper.toState(game));
        GameStatus expectedStatus = winner.map(p -> p == Player.BLACK ? GameStatus.BLACK_WON : GameStatus.WHITE_WON)
                .orElse(GameStatus.DRAW);
        assertThat(game.getStatus()).isEqualTo(expectedStatus);

        // Human is Black: winnerId is the human only on a Black win; null when the bot (White) wins or
        // it's a draw.
        if (game.getStatus() == GameStatus.BLACK_WON) {
            assertThat(game.getWinnerId()).isEqualTo(humanId);
        } else {
            assertThat(game.getWinnerId()).isNull();
        }

        // Practice results leave games played and the win, loss and draw counts unchanged.
        User human = users.findById(humanId).orElseThrow();
        assertThat(human.getGamesPlayed()).isZero();
        assertThat(human.getWins() + human.getLosses() + human.getDraws()).isZero();

        // Replay the recorded history from the initial position; it must reproduce the stored board.
        OthelloState replay = OthelloState.initial();
        for (Move recorded : moves.findByGameIdOrderByMoveNumberAsc(gameId)) {
            replay = rules.applyMove(
                    replay, recorded.isPass() ? OthelloMove.pass() : OthelloMove.at(recorded.getPosition()));
        }
        assertThat(replay.black()).isEqualTo(game.getBoardBlack());
        assertThat(replay.white()).isEqualTo(game.getBoardWhite());

        // A move on the now-terminal game is refused (409); counters remain zero (practice, unrated).
        assertThatThrownBy(() -> gameService.applyMove(gameId, OthelloMove.pass()))
                .isInstanceOf(GameNotInProgressException.class);
        User after = users.findById(humanId).orElseThrow();
        assertThat(after.getGamesPlayed()).isZero();
        assertThat(after.getWins() + after.getLosses() + after.getDraws()).isZero();
    }
}
