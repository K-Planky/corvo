package dev.kplanky.othello.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Initial time per player for PvP games. The scheduler reads its interval and enable flag directly
 * from {@code pvp.clock.*}.
 */
@ConfigurationProperties(prefix = "pvp.clock")
public record PvpClockProperties(Duration initial) {

    public PvpClockProperties {
        if (initial == null) {
            initial = Duration.ofMinutes(5);
        }
    }

    public long initialMs() {
        return initial.toMillis();
    }
}
