package dev.kplanky.othello.domain;

import dev.kplanky.othello.engine.Player;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * The game row holds the current position so resuming a game takes a single read. The ordered
 * {@link Move} history supports replay. Optimistic locking prevents two moves from updating the
 * same position.
 *
 * <p>Bot seats have no user ID. Read {@code status} to determine the outcome because
 * {@code winnerId} is null for both bot wins and draws.
 */
@Entity
@Table(name = "games")
public class Game {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "black_player_id")
    private UUID blackPlayerId;

    @Column(name = "white_player_id")
    private UUID whitePlayerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "opponent_type", nullable = false, length = 32)
    private OpponentType opponentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "pvp_mode", length = 16, updatable = false)
    private PvpMode pvpMode;

    @Enumerated(EnumType.STRING)
    @Column(name = "bot_side", nullable = false, length = 8)
    private BotSide botSide = BotSide.NONE;

    @Enumerated(EnumType.STRING)
    @Column(name = "bot_difficulty", length = 16)
    private BotDifficulty botDifficulty;

    /** The difficulty's rating at creation, preserved if the mapping changes. Null for PvP. */
    @Column(name = "bot_rating")
    private Integer botRating;

    @Column(name = "board_black", nullable = false)
    private long boardBlack;

    @Column(name = "board_white", nullable = false)
    private long boardWhite;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_turn", nullable = false, length = 8)
    private Player currentTurn;

    /**
     * Storing the pass count lets the engine detect two consecutive passes without replaying moves.
     * A placement resets the count.
     */
    @Column(name = "consecutive_passes", nullable = false)
    private int consecutivePasses = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private GameStatus status = GameStatus.IN_PROGRESS;

    @Column(name = "winner_id")
    private UUID winnerId;

    @Column(name = "move_count", nullable = false)
    private int moveCount = 0;

    /**
     * Black's time in milliseconds at the start of the turn. While Black is moving, subtract the
     * elapsed time since {@code turnStartedAt}. Null for untimed games.
     */
    @Column(name = "black_time_ms")
    private Long blackTimeMs;

    /** White's time in milliseconds, with the same semantics as {@link #blackTimeMs}. */
    @Column(name = "white_time_ms")
    private Long whiteTimeMs;

    /**
     * Start of the current turn in a timed game. Each move restarts the clock for the other side.
     */
    @Column(name = "turn_started_at")
    private Instant turnStartedAt;

    @Version
    @Column(nullable = false)
    private long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Public no-arg constructor: JPA requires one, and services build a game via the setters. */
    public Game() {}

    /** Both players select the same mode before play. It stays fixed for the whole game. */
    public static Game multiplayer(PvpMode mode) {
        Game game = new Game();
        game.opponentType = OpponentType.HUMAN_VS_HUMAN;
        game.pvpMode = mode;
        return game;
    }

    public PvpMode getPvpMode() {
        return pvpMode;
    }

    public UUID getId() {
        return id;
    }

    public UUID getBlackPlayerId() {
        return blackPlayerId;
    }

    public void setBlackPlayerId(UUID blackPlayerId) {
        this.blackPlayerId = blackPlayerId;
    }

    public UUID getWhitePlayerId() {
        return whitePlayerId;
    }

    public void setWhitePlayerId(UUID whitePlayerId) {
        this.whitePlayerId = whitePlayerId;
    }

    public OpponentType getOpponentType() {
        return opponentType;
    }

    public void setOpponentType(OpponentType opponentType) {
        this.opponentType = opponentType;
    }

    public BotSide getBotSide() {
        return botSide;
    }

    public void setBotSide(BotSide botSide) {
        this.botSide = botSide;
    }

    public BotDifficulty getBotDifficulty() {
        return botDifficulty;
    }

    public void setBotDifficulty(BotDifficulty botDifficulty) {
        this.botDifficulty = botDifficulty;
    }

    public Integer getBotRating() {
        return botRating;
    }

    public void setBotRating(Integer botRating) {
        this.botRating = botRating;
    }

    public long getBoardBlack() {
        return boardBlack;
    }

    public void setBoardBlack(long boardBlack) {
        this.boardBlack = boardBlack;
    }

    public long getBoardWhite() {
        return boardWhite;
    }

    public void setBoardWhite(long boardWhite) {
        this.boardWhite = boardWhite;
    }

    public Player getCurrentTurn() {
        return currentTurn;
    }

    public void setCurrentTurn(Player currentTurn) {
        this.currentTurn = currentTurn;
    }

    public int getConsecutivePasses() {
        return consecutivePasses;
    }

    public void setConsecutivePasses(int consecutivePasses) {
        this.consecutivePasses = consecutivePasses;
    }

    public GameStatus getStatus() {
        return status;
    }

    public void setStatus(GameStatus status) {
        this.status = status;
    }

    public UUID getWinnerId() {
        return winnerId;
    }

    public void setWinnerId(UUID winnerId) {
        this.winnerId = winnerId;
    }

    public int getMoveCount() {
        return moveCount;
    }

    public void setMoveCount(int moveCount) {
        this.moveCount = moveCount;
    }

    public Long getBlackTimeMs() {
        return blackTimeMs;
    }

    public void setBlackTimeMs(Long blackTimeMs) {
        this.blackTimeMs = blackTimeMs;
    }

    public Long getWhiteTimeMs() {
        return whiteTimeMs;
    }

    public void setWhiteTimeMs(Long whiteTimeMs) {
        this.whiteTimeMs = whiteTimeMs;
    }

    public Instant getTurnStartedAt() {
        return turnStartedAt;
    }

    public void setTurnStartedAt(Instant turnStartedAt) {
        this.turnStartedAt = turnStartedAt;
    }

    public long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
