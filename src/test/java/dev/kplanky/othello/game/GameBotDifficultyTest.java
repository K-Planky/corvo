package dev.kplanky.othello.game;

import static org.assertj.core.api.Assertions.assertThat;

import dev.kplanky.othello.TestcontainersConfiguration;
import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.domain.BotSide;
import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.User;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.repository.MoveRepository;
import dev.kplanky.othello.repository.RatingHistoryRepository;
import dev.kplanky.othello.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** A practice game retains the fixed rating associated with its difficulty at creation. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class GameBotDifficultyTest {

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

    private UUID humanId;

    @BeforeEach
    void setUp() {
        // Delete dependent rows first because tests share a database and can run in any order.
        ratings.deleteAll();
        moves.deleteAll();
        games.deleteAll();
        users.deleteAll();
        humanId = users.save(new User("human", "hash")).getId();
    }

    @Test
    void eachDifficultyStoresItsFixedBotRating() {
        // The human takes Black (botSide WHITE) so no bot opening move runs at creation.
        assertThat(createGame(BotDifficulty.EASY)).isEqualTo(1000);
        assertThat(createGame(BotDifficulty.MEDIUM)).isEqualTo(1500);
        assertThat(createGame(BotDifficulty.HARD)).isEqualTo(1800);
    }

    /** Creates a vs-AI game at {@code difficulty} and returns the bot rating persisted on it. */
    private Integer createGame(BotDifficulty difficulty) {
        UUID gameId = gameService.createVsAiGame(humanId, difficulty, BotSide.WHITE).id();
        Game game = games.findById(gameId).orElseThrow();
        return game.getBotRating();
    }
}
