package dev.kplanky.othello.matchmaking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.kplanky.othello.TestcontainersConfiguration;
import dev.kplanky.othello.domain.BotSide;
import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.OpponentType;
import dev.kplanky.othello.domain.PvpMode;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.repository.MoveRepository;
import dev.kplanky.othello.repository.RatingHistoryRepository;
import dev.kplanky.othello.repository.UserRepository;
import dev.kplanky.othello.ws.PresenceRegistry;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * Matched players receive the same game ID on their personal queues. Leaving prevents pairing, and
 * joining twice cannot create a match with oneself.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class MatchmakingTest {

    @LocalServerPort
    int port;

    @Autowired
    GameRepository games;

    @Autowired
    MoveRepository moves;

    @Autowired
    RatingHistoryRepository ratings;

    @Autowired
    UserRepository users;

    @Autowired
    MatchmakingService matchmaking;

    @Autowired
    PresenceRegistry presence;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private WebSocketStompClient stompClient;

    @BeforeEach
    void setUp() {
        // Clear in FK order so the suite is order-independent (children before parents).
        moves.deleteAll();
        ratings.deleteAll();
        games.deleteAll();
        users.deleteAll();
        // The singleton queue can retain a previous test's user IDs.
        matchmaking.clear();

        stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        stompClient.setMessageConverter(new MappingJackson2MessageConverter());
    }

    @Test
    void pairsTwoPlayersIntoAPvpGameAndPushesMatchFoundToBoth() throws Exception {
        Player alice = register("alice");
        Player bob = register("bob");

        BlockingQueue<Map<String, Object>> aliceQueue = subscribePersonal(alice.token());
        BlockingQueue<Map<String, Object>> bobQueue = subscribePersonal(bob.token());

        // Alice joins first and waits; Bob's join pairs them.
        MatchmakingStatus aliceJoin = joinQueue(alice.token());
        assertThat(aliceJoin.status()).isEqualTo("QUEUED");
        assertThat(aliceJoin.gameId()).isNull();

        MatchmakingStatus bobJoin = joinQueue(bob.token());
        assertThat(bobJoin.status()).isEqualTo("MATCHED");
        assertThat(bobJoin.gameId()).isNotNull();
        UUID gameId = bobJoin.gameId();

        // A HUMAN_VS_HUMAN game exists with both users as participants, one Black one White, no bot.
        Game game = games.findById(gameId).orElseThrow();
        assertThat(game.getOpponentType()).isEqualTo(OpponentType.HUMAN_VS_HUMAN);
        assertThat(game.getPvpMode()).isEqualTo(PvpMode.RANKED);
        assertThat(game.getBotSide()).isEqualTo(BotSide.NONE);
        assertThat(game.getBotDifficulty()).isNull();
        assertThat(game.getBotRating()).isNull();
        assertThat(List.of(game.getBlackPlayerId(), game.getWhitePlayerId()))
                .containsExactlyInAnyOrder(alice.id(), bob.id());

        // Both players receive MATCH_FOUND carrying the new gameId on their personal queue.
        assertMatchFound(aliceQueue, gameId, PvpMode.RANKED);
        assertMatchFound(bobQueue, gameId, PvpMode.RANKED);
    }

    @Test
    void twoIndependentGuestsCanPlayTogetherAndReceiveQuickPlayNotifications() throws Exception {
        Player first = guest();
        Player second = guest();
        assertThat(first.id()).isNotEqualTo(second.id());
        var firstQueue = subscribePersonal(first.token());
        var secondQueue = subscribePersonal(second.token());

        assertThat(joinQueue(first.token(), PvpMode.QUICK_PLAY).status()).isEqualTo("QUEUED");
        UUID id = joinQueue(second.token(), PvpMode.QUICK_PLAY).gameId();
        Game game = games.findById(id).orElseThrow();
        assertThat(game.getPvpMode()).isEqualTo(PvpMode.QUICK_PLAY);
        assertThat(List.of(game.getBlackPlayerId(), game.getWhitePlayerId()))
                .containsExactlyInAnyOrder(first.id(), second.id());
        assertMatchFound(firstQueue, id, PvpMode.QUICK_PLAY);
        assertMatchFound(secondQueue, id, PvpMode.QUICK_PLAY);
    }

    @Test
    void onlyRegisteredPlayersCanEnterRankedAndTheModesNeverCross() throws Exception {
        Player alice = register("alice");
        Player visitor = guest();
        Player bob = register("bob");
        Player carol = register("carol");

        assertThat(joinQueue(alice.token(), PvpMode.RANKED).status()).isEqualTo("QUEUED");
        assertThat(joinQueue(visitor.token(), PvpMode.QUICK_PLAY).status()).isEqualTo("QUEUED");
        assertThatThrownBy(() -> joinQueue(visitor.token(), PvpMode.RANKED))
                .isInstanceOf(HttpClientErrorException.Forbidden.class)
                .hasMessageContaining("Sign in to play Ranked");
        assertThatThrownBy(() -> joinQueue(visitor.token()))
                .isInstanceOf(HttpClientErrorException.Forbidden.class);
        assertThat(games.count()).isZero();

        Game ranked = games.findById(joinQueue(bob.token(), PvpMode.RANKED).gameId()).orElseThrow();
        Game quick = games.findById(joinQueue(carol.token(), PvpMode.QUICK_PLAY).gameId()).orElseThrow();
        assertThat(ranked.getPvpMode()).isEqualTo(PvpMode.RANKED);
        assertThat(List.of(ranked.getBlackPlayerId(), ranked.getWhitePlayerId()))
                .containsExactlyInAnyOrder(alice.id(), bob.id());
        assertThat(quick.getPvpMode()).isEqualTo(PvpMode.QUICK_PLAY);
        assertThat(List.of(quick.getBlackPlayerId(), quick.getWhitePlayerId()))
                .containsExactlyInAnyOrder(visitor.id(), carol.id());
    }

    @Test
    void switchingQueuesRemovesThePreviousEntry() throws Exception {
        Player alice = register("alice");
        Player visitor = guest();
        Player bob = register("bob");
        assertThat(joinQueue(alice.token(), PvpMode.QUICK_PLAY).status()).isEqualTo("QUEUED");
        assertThat(joinQueue(alice.token(), PvpMode.RANKED).status()).isEqualTo("QUEUED");
        assertThat(joinQueue(visitor.token(), PvpMode.QUICK_PLAY).status()).isEqualTo("QUEUED");
        assertThat(joinQueue(bob.token(), PvpMode.RANKED).status()).isEqualTo("MATCHED");
        assertThat(games.count()).isOne();
    }

    @Test
    void closingTheLastConnectionRemovesAWaitingGuest() throws Exception {
        Player first = guest();
        StompSession session = connect(first.token());
        await().atMost(5, TimeUnit.SECONDS).until(() -> presence.isOnline(first.id()));
        assertThat(joinQueue(first.token(), PvpMode.QUICK_PLAY).status()).isEqualTo("QUEUED");

        session.disconnect();
        await().atMost(5, TimeUnit.SECONDS).until(() -> !presence.isOnline(first.id()));
        assertThat(joinQueue(guest().token(), PvpMode.QUICK_PLAY).status()).isEqualTo("QUEUED");
        assertThat(games.count()).isZero();
    }

    @Test
    void leavingTheQueuePreventsPairing() throws Exception {
        Player alice = register("alice");
        Player carol = register("carol");

        assertThat(joinQueue(alice.token()).status()).isEqualTo("QUEUED");
        leaveQueue(alice.token());

        // Carol joins an empty queue (Alice left) → she waits, no game is created.
        assertThat(joinQueue(carol.token()).status()).isEqualTo("QUEUED");
        assertThat(games.count()).isZero();
    }

    @Test
    void doubleJoinIsIdempotentAndNeverSelfPairs() throws Exception {
        Player alice = register("alice");

        assertThat(joinQueue(alice.token()).status()).isEqualTo("QUEUED");
        // A second join by the same user must not pair her with herself.
        assertThat(joinQueue(alice.token()).status()).isEqualTo("QUEUED");
        assertThat(games.count()).isZero();
    }

    private record Player(UUID id, String token) {}

    private record MatchmakingStatus(String status, UUID gameId) {}

    private void assertMatchFound(BlockingQueue<Map<String, Object>> queue, UUID gameId, PvpMode mode)
            throws Exception {
        Map<String, Object> event = queue.poll(5, TimeUnit.SECONDS);
        assertThat(event).isNotNull();
        assertThat(event.get("type")).isEqualTo("MATCH_FOUND");
        @SuppressWarnings("unchecked")
        Map<String, Object> state = (Map<String, Object>) event.get("state");
        assertThat(state.get("id")).isEqualTo(gameId.toString());
        assertThat(state.get("opponentType")).isEqualTo("HUMAN_VS_HUMAN");
        assertThat(state.get("pvpMode")).isEqualTo(mode.name());
    }

    private Player guest() throws Exception {
        JsonNode auth = objectMapper.readTree(RestClient.create()
                .post()
                .uri("http://localhost:" + port + "/api/auth/guest")
                .retrieve()
                .body(String.class));
        return new Player(UUID.fromString(auth.at("/user/id").asText()), auth.get("token").asText());
    }

    private Player register(String username) throws Exception {
        JsonNode auth = objectMapper.readTree(RestClient.create()
                .post()
                .uri("http://localhost:" + port + "/api/auth/register")
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .body("{\"username\":\"" + username + "\",\"password\":\"correcthorse\"}")
                .retrieve()
                .body(String.class));
        return new Player(
                UUID.fromString(auth.get("user").get("id").asText()), auth.get("token").asText());
    }

    private MatchmakingStatus joinQueue(String token) throws Exception {
        return joinQueue(token, null);
    }

    private MatchmakingStatus joinQueue(String token, PvpMode mode) throws Exception {
        String query = mode == null ? "" : "?mode=" + mode;
        JsonNode body = objectMapper.readTree(RestClient.create()
                .post()
                .uri("http://localhost:" + port + "/api/matchmaking/queue" + query)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .body(String.class));
        JsonNode gameId = body.get("gameId");
        return new MatchmakingStatus(
                body.get("status").asText(),
                gameId == null || gameId.isNull() ? null : UUID.fromString(gameId.asText()));
    }

    private void leaveQueue(String token) {
        RestClient.create()
                .delete()
                .uri("http://localhost:" + port + "/api/matchmaking/queue")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve()
                .toBodilessEntity();
    }

    private StompSession connect(String token) throws Exception {
        StompHeaders headers = new StompHeaders();
        headers.add(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        return stompClient
                .connectAsync(
                        "ws://localhost:" + port + "/ws",
                        new WebSocketHttpHeaders(),
                        headers,
                        new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);
    }

    private BlockingQueue<Map<String, Object>> subscribePersonal(String token) throws Exception {
        StompSession session = connect(token);
        BlockingQueue<Map<String, Object>> sink = new LinkedBlockingQueue<>();
        session.subscribe("/user/queue/notifications", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders h) {
                return Map.class;
            }

            @SuppressWarnings("unchecked")
            @Override
            public void handleFrame(StompHeaders h, Object payload) {
                sink.add((Map<String, Object>) payload);
            }
        });
        // Let the SUBSCRIBE register before a join can trigger the push.
        Thread.sleep(300);
        return sink;
    }
}
