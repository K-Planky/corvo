package dev.kplanky.othello.matchmaking;

public class RankedAccountRequiredException extends RuntimeException {

    public RankedAccountRequiredException() {
        super("Sign in to play Ranked.");
    }
}
