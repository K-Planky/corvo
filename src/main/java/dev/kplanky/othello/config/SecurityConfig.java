package dev.kplanky.othello.config;

import dev.kplanky.othello.auth.JwtAuthenticationFilter;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless HTTP security. {@link JwtAuthenticationFilter} authenticates bearer tokens before the
 * authorization rules below run.
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtFilter)
            throws Exception {
        http.csrf(csrf -> csrf.disable())
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // The JWT filter skips internal error dispatches. Requiring authentication
                        // again here would replace the original 403, 409 or 422 with a 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        // Keep /api/auth/me protected.
                        .requestMatchers("/health", "/api/auth/guest", "/api/auth/register", "/api/auth/login")
                        .permitAll()
                        // Authenticate the JWT on STOMP CONNECT after the HTTP upgrade.
                        .requestMatchers("/ws/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/leaderboard", "/api/users/*/stats")
                        .permitAll()
                        // The lobby is available before the first game or sign-in.
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/assets/**",
                                "/*.svg", "/*.png", "/*.ico", "/*.webmanifest")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                // Return HTTP 401 instead of redirecting API clients to a login form.
                .exceptionHandling(eh ->
                        eh.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
