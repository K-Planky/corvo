package dev.kplanky.othello.web;

import dev.kplanky.othello.auth.DuplicateRegistrationException;
import dev.kplanky.othello.auth.InvalidCredentialsException;
import dev.kplanky.othello.matchmaking.RankedAccountRequiredException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Returns user-facing authentication and validation messages as {@link ApiError}. Game exceptions
 * include internal IDs, so the client translates their HTTP status instead.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiError> handleInvalidCredentials(InvalidCredentialsException ex) {
        return body(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(DuplicateRegistrationException.class)
    public ResponseEntity<ApiError> handleDuplicateRegistration(DuplicateRegistrationException ex) {
        return body(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(RankedAccountRequiredException.class)
    public ResponseEntity<ApiError> handleRankedAccountRequired(RankedAccountRequiredException ex) {
        return body(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    /** Report the first field error for an invalid request body. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException ex) {
        FieldError first = ex.getBindingResult().getFieldError();
        String message =
                first == null
                        ? "Some fields are invalid."
                        : first.getField() + " " + first.getDefaultMessage();
        return body(HttpStatus.BAD_REQUEST, message);
    }

    private static ResponseEntity<ApiError> body(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiError(status.value(), message));
    }
}
