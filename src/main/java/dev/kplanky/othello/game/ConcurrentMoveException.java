package dev.kplanky.othello.game;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * A competing move updated the game version or claimed the same move number. The losing transaction
 * rolls back and the client gets HTTP 409 so it can reload the position.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class ConcurrentMoveException extends RuntimeException {

    public ConcurrentMoveException(UUID gameId, Throwable cause) {
        super("concurrent move on game " + gameId + "; retry against the current state", cause);
    }
}
