package dev.kplanky.othello.web;

import dev.kplanky.othello.auth.JwtService.JwtPrincipal;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Returns the authenticated identity so clients can verify a bearer token. */
@RestController
@RequestMapping("/api/ping")
public class PingController {

    @GetMapping
    public Map<String, Object> ping(@AuthenticationPrincipal JwtPrincipal principal) {
        return Map.of("userId", principal.userId(), "username", principal.username());
    }
}
