package dev.kplanky.othello.auth;

import dev.kplanky.othello.auth.dto.AuthResponse;
import dev.kplanky.othello.auth.dto.LoginRequest;
import dev.kplanky.othello.auth.dto.RegisterRequest;
import dev.kplanky.othello.auth.dto.UserResponse;
import dev.kplanky.othello.domain.User;
import dev.kplanky.othello.repository.UserRepository;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues signed tokens for guests and accounts and reloads the current player from the database.
 */
@Service
public class AuthService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    /** Keep the BCrypt cost comparable for unknown users and incorrect passwords. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyHash = passwordEncoder.encode("invalid-credentials-timing-placeholder");
    }

    @Transactional
    public AuthResponse guest() {
        return session(users.save(User.guest()));
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        // The unique index also covers concurrent registrations that pass this check.
        if (users.existsByUsername(request.username())) {
            throw new DuplicateRegistrationException("username already taken");
        }

        String passwordHash = passwordEncoder.encode(request.password());
        User user = new User(request.username(), passwordHash);
        try {
            user = users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateRegistrationException("username already registered");
        }

        return session(user);
    }

    /**
     * Verify credentials and issue a token. An unknown username and a wrong password both raise the
     * same {@link InvalidCredentialsException} (401) so the response can't be used to enumerate
     * accounts.
     */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        User user = users.findByUsername(request.username()).orElse(null);
        String hash = user != null ? user.getPasswordHash() : dummyHash;
        boolean matches = passwordEncoder.matches(request.password(), hash);
        if (user == null || !matches) {
            throw new InvalidCredentialsException();
        }
        return session(user);
    }

    private AuthResponse session(User user) {
        return new AuthResponse(jwtService.issueToken(user), UserResponse.from(user));
    }

    /** Reload the account and its current rating. A token for a deleted user yields HTTP 401. */
    @Transactional(readOnly = true)
    public UserResponse me(UUID userId) {
        return users.findById(userId).map(UserResponse::from).orElseThrow(InvalidCredentialsException::new);
    }
}
