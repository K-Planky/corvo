package dev.kplanky.othello.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import dev.kplanky.othello.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Docker build supplies the SPA assets. A missing file can return 404 in tests. A 401 would
 * mean the sign-in page itself requires authentication.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class StaticSpaAccessTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void spaShellPathsArePermittedWithoutAuth() throws Exception {
        for (String path : new String[] {"/", "/index.html", "/assets/index-abc123.js", "/crow.svg"}) {
            int statusCode = mockMvc.perform(get(path)).andReturn().getResponse().getStatus();
            assertThat(statusCode)
                    .as("GET %s must be permitted (not 401), it's the SPA shell", path)
                    .isNotEqualTo(HttpStatus.UNAUTHORIZED.value());
        }
    }

    @Test
    void apiStaysProtectedWithoutAuth() throws Exception {
        mockMvc.perform(get("/api/games")).andExpect(status().isUnauthorized());
    }
}
