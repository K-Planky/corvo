package dev.kplanky.othello.game;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Triggers {@link DisconnectPolicyService#sweep()} periodically. Tests can disable the timer and
 * check deadlines directly.
 */
@Component
@ConditionalOnProperty(
        name = "pvp.disconnect.scheduler-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class DisconnectScheduler {

    private final DisconnectPolicyService disconnectPolicyService;

    public DisconnectScheduler(DisconnectPolicyService disconnectPolicyService) {
        this.disconnectPolicyService = disconnectPolicyService;
    }

    @Scheduled(fixedDelayString = "${pvp.disconnect.check-interval-ms:1000}")
    public void tick() {
        disconnectPolicyService.sweep();
    }
}
