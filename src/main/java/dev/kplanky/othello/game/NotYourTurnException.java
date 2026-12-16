package dev.kplanky.othello.game;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** An out-of-turn move by a participant maps to HTTP 409. */
@ResponseStatus(HttpStatus.CONFLICT)
public class NotYourTurnException extends RuntimeException {

    public NotYourTurnException(UUID gameId) {
        super("not the caller's turn in game " + gameId);
    }
}
