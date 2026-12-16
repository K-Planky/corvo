package dev.kplanky.othello.game;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Triggers {@link TurnClockService#sweep()} periodically. Tests can disable the timer and check
 * clocks directly.
 */
@Component
@ConditionalOnProperty(name = "pvp.clock.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class TurnClockScheduler {

    private final TurnClockService turnClockService;

    public TurnClockScheduler(TurnClockService turnClockService) {
        this.turnClockService = turnClockService;
    }

    @Scheduled(fixedDelayString = "${pvp.clock.check-interval-ms:1000}")
    public void tick() {
        turnClockService.sweep();
    }
}
