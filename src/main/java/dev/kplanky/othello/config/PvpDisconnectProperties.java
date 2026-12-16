package dev.kplanky.othello.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Time a disconnected player has to return before forfeiting a PvP game. The scheduler reads its
 * interval and enable flag directly from {@code pvp.disconnect.*}.
 */
@ConfigurationProperties(prefix = "pvp.disconnect")
public record PvpDisconnectProperties(Duration grace) {

    public PvpDisconnectProperties {
        if (grace == null) {
            grace = Duration.ofSeconds(30);
        }
    }

    public long graceMs() {
        return grace.toMillis();
    }
}
