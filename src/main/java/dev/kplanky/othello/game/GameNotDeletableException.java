package dev.kplanky.othello.game;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Deleting a multiplayer match or a finished game conflicts with its state (HTTP 409). Only
 * unfinished practice games can be discarded.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class GameNotDeletableException extends RuntimeException {

    public GameNotDeletableException(UUID gameId, String reason) {
        super("game " + gameId + " cannot be deleted: " + reason);
    }
}
