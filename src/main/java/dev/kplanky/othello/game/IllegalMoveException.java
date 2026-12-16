package dev.kplanky.othello.game;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An illegal placement or a pass with a legal placement available maps to HTTP 422. */
@ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
public class IllegalMoveException extends RuntimeException {

    public IllegalMoveException(UUID gameId, String reason) {
        super("illegal move in game " + gameId + ": " + reason);
    }
}
