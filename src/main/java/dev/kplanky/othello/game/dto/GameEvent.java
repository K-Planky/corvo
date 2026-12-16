package dev.kplanky.othello.game.dto;

/**
 * A WebSocket event with a game snapshot. Moves, results and presence events use the game topic.
 * Turn and match notifications use the player's personal queue. Presence changes leave the position
 * unchanged.
 */
public record GameEvent(String type, GameStateResponse state) {

    public static final String MOVE_MADE = "MOVE_MADE";
    public static final String GAME_OVER = "GAME_OVER";
    public static final String YOUR_TURN = "YOUR_TURN";
    public static final String MATCH_FOUND = "MATCH_FOUND";
    public static final String OPPONENT_DISCONNECTED = "OPPONENT_DISCONNECTED";
    public static final String OPPONENT_RECONNECTED = "OPPONENT_RECONNECTED";

    public static GameEvent moveMade(GameStateResponse state) {
        return new GameEvent(MOVE_MADE, state);
    }

    public static GameEvent gameOver(GameStateResponse state) {
        return new GameEvent(GAME_OVER, state);
    }

    public static GameEvent yourTurn(GameStateResponse state) {
        return new GameEvent(YOUR_TURN, state);
    }

    public static GameEvent matchFound(GameStateResponse state) {
        return new GameEvent(MATCH_FOUND, state);
    }

    public static GameEvent opponentDisconnected(GameStateResponse state) {
        return new GameEvent(OPPONENT_DISCONNECTED, state);
    }

    public static GameEvent opponentReconnected(GameStateResponse state) {
        return new GameEvent(OPPONENT_RECONNECTED, state);
    }
}
