package dev.kplanky.othello.game;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Rejects moves on ended or abandoned games with HTTP 409 to prevent counting a result twice. */
@ResponseStatus(HttpStatus.CONFLICT)
public class GameNotInProgressException extends RuntimeException {

    public GameNotInProgressException(UUID gameId) {
        super("game " + gameId + " is not in progress");
    }
}
