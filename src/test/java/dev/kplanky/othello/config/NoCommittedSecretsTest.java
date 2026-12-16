package dev.kplanky.othello.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Read the packaged properties before Spring resolves placeholders so a hardcoded credential or
 * inline fallback is visible even when tests supply environment variables.
 */
class NoCommittedSecretsTest {

    /** A bare env placeholder with no inline default: {@code ${NAME}}, never {@code ${NAME:default}}. */
    private static final Pattern BARE_ENV_PLACEHOLDER = Pattern.compile("^\\$\\{[A-Z0-9_]+}$");

    private Properties loadProperties() throws IOException {
        Properties properties = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            assertThat(in)
                    .as("application.properties should be packaged on the classpath")
                    .isNotNull();
            properties.load(in);
        }
        return properties;
    }

    @Test
    void jwtSigningKeyIsEnvSourcedWithoutDefault() throws IOException {
        String value = loadProperties().getProperty("jwt.secret");
        assertThat(value).as("jwt.secret must be present").isNotNull();
        assertThat(value)
                .as("jwt.secret must be a bare env placeholder (${JWT_SECRET}) with no committed default")
                .matches(BARE_ENV_PLACEHOLDER);
    }

    @Test
    void dbPasswordIsEnvSourcedWithoutDefault() throws IOException {
        String value = loadProperties().getProperty("spring.datasource.password");
        assertThat(value).as("spring.datasource.password must be present").isNotNull();
        assertThat(value)
                .as("DB password must be a bare env placeholder (${DB_PASSWORD}) with no committed default")
                .matches(BARE_ENV_PLACEHOLDER);
    }

    @Test
    void secretBearingPropertiesContainNoLiteralValue() throws IOException {
        Properties properties = loadProperties();
        // Check new credential properties as well as the known database and JWT settings.
        for (String key : properties.stringPropertyNames()) {
            String lower = key.toLowerCase();
            if (lower.contains("password") || lower.contains("secret") || lower.endsWith(".key")) {
                String value = properties.getProperty(key);
                assertThat(value)
                        .as("credential property '%s' must be an env placeholder, not a literal", key)
                        .startsWith("${")
                        .doesNotContain(":"); // no inline default → no committed fallback secret
            }
        }
    }
}
