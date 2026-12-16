package dev.kplanky.othello.game;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Rejects a nonparticipant with HTTP 403 before checking whose turn it is. */
@ResponseStatus(HttpStatus.FORBIDDEN)
public class NotAGameParticipantException extends RuntimeException {

    public NotAGameParticipantException(UUID gameId) {
        super("caller is not a participant in game " + gameId);
    }
}
