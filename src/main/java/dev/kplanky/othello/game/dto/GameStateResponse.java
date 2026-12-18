package dev.kplanky.othello.game.dto;

import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.domain.BotSide;
import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.GameStatus;
import dev.kplanky.othello.domain.OpponentType;
import dev.kplanky.othello.domain.PvpMode;
import dev.kplanky.othello.engine.Player;
import java.util.List;
import java.util.UUID;

/**
 * Game snapshot for one caller. An empty {@code legalMoves} means a forced pass only on the
 * caller's turn in a live game. Other viewers and finished games also get an empty list.
 *
 * <p>JavaScript numbers cannot represent every 64-bit bitboard exactly. Clients can render
 * {@code cells} instead. Its 64 characters use {@code B}, {@code W} or {@code .} at index
 * {@code row * 8 + col}, matching move positions.
 *
 * <p>Clock values are milliseconds remaining at the time of the snapshot. Only the active player's
 * clock runs. Both values are null in untimed games.
 */
public record GameStateResponse(
        UUID id,
        OpponentType opponentType,
        PvpMode pvpMode,
        UUID blackPlayerId,
        UUID whitePlayerId,
        BotSide botSide,
        BotDifficulty botDifficulty,
        long boardBlack,
        long boardWhite,
        String cells,
        Player currentTurn,
        GameStatus status,
        UUID winnerId,
        int moveCount,
        int blackDiscs,
        int whiteDiscs,
        List<Integer> legalMoves,
        Long blackTimeRemainingMs,
        Long whiteTimeRemainingMs) {

    /** Builds a snapshot for an untimed game. */
    public static GameStateResponse of(Game game, List<Integer> legalMoves) {
        return of(game, legalMoves, null, null);
    }

    public static GameStateResponse of(
            Game game, List<Integer> legalMoves, Long blackTimeRemainingMs, Long whiteTimeRemainingMs) {
        return new GameStateResponse(
                game.getId(),
                game.getOpponentType(),
                game.getPvpMode(),
                game.getBlackPlayerId(),
                game.getWhitePlayerId(),
                game.getBotSide(),
                game.getBotDifficulty(),
                game.getBoardBlack(),
                game.getBoardWhite(),
                renderCells(game.getBoardBlack(), game.getBoardWhite()),
                game.getCurrentTurn(),
                game.getStatus(),
                game.getWinnerId(),
                game.getMoveCount(),
                Long.bitCount(game.getBoardBlack()),
                Long.bitCount(game.getBoardWhite()),
                List.copyOf(legalMoves),
                blackTimeRemainingMs,
                whiteTimeRemainingMs);
    }

    /** Flattens the two bitboards into a 64-char {@code B}/{@code W}/{@code .} string, index = square. */
    private static String renderCells(long black, long white) {
        char[] cells = new char[64];
        for (int square = 0; square < 64; square++) {
            long mask = 1L << square;
            cells[square] = (black & mask) != 0 ? 'B' : (white & mask) != 0 ? 'W' : '.';
        }
        return new String(cells);
    }
}
