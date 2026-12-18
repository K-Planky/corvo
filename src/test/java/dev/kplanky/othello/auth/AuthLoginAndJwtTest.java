package dev.kplanky.othello.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.kplanky.othello.TestcontainersConfiguration;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.repository.MoveRepository;
import dev.kplanky.othello.repository.RatingHistoryRepository;
import dev.kplanky.othello.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Exercises login and bearer authentication through the HTTP filter chain. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthLoginAndJwtTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    UserRepository users;

    @Autowired
    GameRepository games;

    @Autowired
    MoveRepository moves;

    @Autowired
    RatingHistoryRepository ratings;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void clean() throws Exception {
        // Delete child rows first because other tests share this database.
        ratings.deleteAll();
        moves.deleteAll();
        games.deleteAll();
        users.deleteAll();
        register("dave", "correcthorse");
    }

    @Test
    void loginWithValidCredentialsReturnsToken() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dave\",\"password\":\"correcthorse\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.guest").value(false))
                .andExpect(jsonPath("$.user.username").value("dave"));
    }

    @Test
    void guestCanRestoreTheirOwnSessionAndPlayWithoutCredentials() throws Exception {
        String body = mockMvc.perform(post("/api/auth/guest"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.guest").value(true))
                .andExpect(jsonPath("$.user.eloRating").isEmpty())
                .andReturn().getResponse().getContentAsString();
        JsonNode auth = objectMapper.readTree(body);
        String id = auth.at("/user/id").asText();
        String bearer = "Bearer " + auth.get("token").asText();

        assertThat(users.findById(UUID.fromString(id)).orElseThrow().getPasswordHash()).isNull();
        mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.guest").value(true))
                .andExpect(jsonPath("$.username").value("Guest"));
        mockMvc.perform(post("/api/games").header(HttpHeaders.AUTHORIZATION, bearer)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"difficulty\":\"EASY\",\"botSide\":\"WHITE\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.blackPlayerId").value(id))
                .andExpect(jsonPath("$.pvpMode").isEmpty());

        // A guest display name does not occupy a login name or reserve it for future use.
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"Guest\",\"password\":\"correcthorse\"}"))
                .andExpect(status().isUnauthorized());
        register("Guest", "correcthorse");
    }

    @Test
    void loginWithWrongPasswordReturns401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"dave\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                // Generic, account-non-enumerating reason, surfaced in the body for the client.
                .andExpect(jsonPath("$.message").value("invalid username or password"));
    }

    @Test
    void loginWithUnknownUserReturns401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"correcthorse\"}"))
                .andExpect(status().isUnauthorized())
                // Identical reason as the wrong-password case so the response can't enumerate users.
                .andExpect(jsonPath("$.message").value("invalid username or password"));
    }

    @Test
    void protectedEndpointWithValidTokenReturns200() throws Exception {
        String token = loginAndGetToken("dave", "correcthorse");

        mockMvc.perform(get("/api/ping").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("dave"))
                .andExpect(jsonPath("$.userId").isNotEmpty());
    }

    @Test
    void protectedEndpointWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/ping")).andExpect(status().isUnauthorized());
    }

    @Test
    void meWithValidTokenReturnsTheCurrentUser() throws Exception {
        String token = loginAndGetToken("dave", "correcthorse");

        mockMvc.perform(get("/api/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("dave"))
                // Carries the live Elo so a returning client / a just-finished game reads the current
                // rating rather than the stale value from the original login response.
                .andExpect(jsonPath("$.eloRating").isNumber());
    }

    @Test
    void meWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointWithMalformedTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/ping").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointWithTamperedTokenReturns401() throws Exception {
        String token = loginAndGetToken("dave", "correcthorse");
        // Flip the last character of the signature so verification fails.
        char last = token.charAt(token.length() - 1);
        String tampered = token.substring(0, token.length() - 1) + (last == 'A' ? 'B' : 'A');

        mockMvc.perform(get("/api/ping").header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    private String loginAndGetToken(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode node = objectMapper.readTree(body);
        return node.get("token").asText();
    }

    private void register(String username, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}"
                                .formatted(username, password)))
                .andExpect(status().isCreated());
    }
}
