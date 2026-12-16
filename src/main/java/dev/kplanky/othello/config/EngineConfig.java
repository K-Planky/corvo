package dev.kplanky.othello.config;

import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.othello.OthelloMove;
import dev.kplanky.othello.engine.othello.OthelloRules;
import dev.kplanky.othello.engine.othello.OthelloState;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Exposes the Othello rules through {@link GameRules} while keeping the engine independent of
 * Spring.
 */
@Configuration
@EnableConfigurationProperties(BotProperties.class)
public class EngineConfig {

    @Bean
    public GameRules<OthelloState, OthelloMove> othelloRules() {
        return new OthelloRules();
    }
}
