package dev.kplanky.othello.config;

import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Runs CPU-intensive bot searches in a bounded pool and enables scheduled checks for PvP timeouts
 * and disconnects.
 */
@Configuration
@EnableAsync
@EnableScheduling
@EnableConfigurationProperties({PvpClockProperties.class, PvpDisconnectProperties.class})
public class AsyncConfig implements AsyncConfigurer {

    private static final Logger log = LoggerFactory.getLogger(AsyncConfig.class);

    @Bean(name = "botExecutor")
    public Executor botExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("bot-reply-");
        // The human move has already committed. On saturation, log and drop the reply so the
        // request thread neither blocks on a search nor reports a failed move.
        executor.setRejectedExecutionHandler((task, exec) ->
                log.error("botExecutor saturated (active={}, queue={}); dropping a vs-AI reply task",
                        exec.getActiveCount(), exec.getQueue().size()));
        executor.initialize();
        return executor;
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return new SimpleAsyncUncaughtExceptionHandler();
    }
}
