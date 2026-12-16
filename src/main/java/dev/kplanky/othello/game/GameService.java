package dev.kplanky.othello.game;

import dev.kplanky.othello.domain.BotDifficulty;
import dev.kplanky.othello.domain.BotSide;
import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.GameStatus;
import dev.kplanky.othello.domain.Move;
import dev.kplanky.othello.domain.OpponentType;
import dev.kplanky.othello.config.BotProperties;
import dev.kplanky.othello.config.PvpClockProperties;
import dev.kplanky.othello.domain.RatingHistory;
import dev.kplanky.othello.domain.User;
import dev.kplanky.othello.engine.GameRules;
import dev.kplanky.othello.engine.Player;
import dev.kplanky.othello.engine.othello.OthelloMove;
import dev.kplanky.othello.engine.othello.OthelloState;
import dev.kplanky.othello.game.dto.GameStateResponse;
import dev.kplanky.othello.game.dto.MoveResponse;
import dev.kplanky.othello.rating.Elo;
import dev.kplanky.othello.repository.GameRepository;
import dev.kplanky.othello.repository.MoveRepository;
import dev.kplanky.othello.repository.RatingHistoryRepository;
import dev.kplanky.othello.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Applies moves and resolves outcomes. Each transaction keeps the {@link Game} snapshot, ordered
 * move history and any PvP rating changes in sync. Bot replies and opponent notifications run after
 * commit by default.
 */
@Service
public class GameService {

    private final GameRepository games;
    private final MoveRepository moves;
    private final UserRepository users;
    private final RatingHistoryRepository ratings;
    private final GameRules<OthelloState, OthelloMove> rules;
    private final BotEngine botEngine;
    private final GameStateMapper mapper;
    private final ApplicationEventPublisher events;
    private final BotProperties botProperties;
    private final PvpClockProperties clockProperties;

    public GameService(
            GameRepository games,
            MoveRepository moves,
            UserRepository users,
            RatingHistoryRepository ratings,
            GameRules<OthelloState, OthelloMove> rules,
            BotEngine botEngine,
            GameStateMapper mapper,
            ApplicationEventPublisher events,
            BotProperties botProperties,
            PvpClockProperties clockProperties) {
        this.games = games;
        this.moves = moves;
        this.users = users;
        this.ratings = ratings;
        this.rules = rules;
        this.botEngine = botEngine;
        this.mapper = mapper;
        this.events = events;
        this.botProperties = botProperties;
        this.clockProperties = clockProperties;
    }

    /**
     * Creates a practice game and returns the position on the human's first turn. The bot's seat
     * has no user ID.
     */
    @Transactional
    public GameStateResponse createVsAiGame(UUID userId, BotDifficulty difficulty, BotSide botSide) {
        if (botSide != BotSide.BLACK && botSide != BotSide.WHITE) {
            throw new InvalidGameRequestException("botSide must be BLACK or WHITE for a vs-AI game");
        }
        if (difficulty == null) {
            throw new InvalidGameRequestException("difficulty is required");
        }

        Game game = new Game();
        game.setOpponentType(OpponentType.HUMAN_VS_AI);
        game.setBotSide(botSide);
        game.setBotDifficulty(difficulty);
        // Preserve the rating associated with this difficulty when the game began.
        game.setBotRating(botEngine.ratingFor(difficulty));
        if (botSide == BotSide.BLACK) {
            game.setWhitePlayerId(userId);
        } else {
            game.setBlackPlayerId(userId);
        }
        mapper.writeState(game, rules.initialState());
        game = games.save(game);

        if (botSide == BotSide.BLACK) {
            // Record Black's opening move in the same history as subsequent moves.
            applyToGame(game, botEngine.searchFor(difficulty).bestMove(mapper.toState(game)));
        }

        return toResponse(game, userId);
    }

    /** Creates a timed game for a matched pair and returns the ID shared by both players. */
    @Transactional
    public UUID createPvpGame(UUID playerA, UUID playerB) {
        Game game = new Game();
        game.setOpponentType(OpponentType.HUMAN_VS_HUMAN);
        // Random side assignment for fairness (Black moves first).
        boolean aIsBlack = ThreadLocalRandom.current().nextBoolean();
        game.setBlackPlayerId(aIsBlack ? playerA : playerB);
        game.setWhitePlayerId(aIsBlack ? playerB : playerA);
        mapper.writeState(game, rules.initialState());
        // Both players start with the same time. Black's clock starts immediately.
        long bank = clockProperties.initialMs();
        game.setBlackTimeMs(bank);
        game.setWhiteTimeMs(bank);
        game.setTurnStartedAt(Instant.now());
        game = games.save(game);
        return game.getId();
    }

    /**
     * Applies one engine move without checking caller identity or scheduling a reply. Client
     * requests must use {@link #submitMove} for authorization.
     */
    @Transactional
    public GameStateResponse applyMove(UUID gameId, OthelloMove move) {
        Game game = games.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
        applyToGame(game, move);
        return toResponse(game, null);
    }

    /**
     * Validates and records the caller's move. By default the response includes only that move.
     * After commit, a listener notifies the PvP opponent or schedules the bot reply. With
     * asynchronous replies disabled, the bot moves in the same transaction.
     */
    @Transactional
    public GameStateResponse submitMove(UUID gameId, UUID callerId, OthelloMove move) {
        Game game = games.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
        authorizeMove(game, callerId, move);
        boolean async = botProperties.asyncReply() && game.getOpponentType() == OpponentType.HUMAN_VS_AI;
        try {
            applyToGame(game, move);
            if (!async) {
                playBotReplyIfDue(game);
            }
            // Flush here so a conflict can be reported as HTTP 409 before returning.
            games.flush();
        } catch (ObjectOptimisticLockingFailureException | DataIntegrityViolationException e) {
            // A race can violate either the game version or the unique move number.
            throw new ConcurrentMoveException(gameId, e);
        }
        if (async) {
            // The listener also handles a human move that ended the game.
            events.publishEvent(new AiReplyRequested(gameId, callerId));
        } else if (game.getOpponentType() == OpponentType.HUMAN_VS_HUMAN) {
            // The opponent needs a notification because only the mover receives the HTTP response.
            events.publishEvent(new PvpMoveApplied(gameId, callerId));
        }
        return toResponse(game, callerId);
    }

    /** Builds the opponent's view of a committed PvP move, including their legal replies. */
    @Transactional(readOnly = true)
    public Optional<PvpMovePush> planPvpPush(UUID gameId, UUID moverId) {
        Game game = games.findById(gameId).orElse(null);
        if (game == null || game.getOpponentType() != OpponentType.HUMAN_VS_HUMAN) {
            return Optional.empty();
        }
        UUID opponentId = moverId.equals(game.getBlackPlayerId())
                ? game.getWhitePlayerId()
                : game.getBlackPlayerId();
        boolean terminal = game.getStatus() != GameStatus.IN_PROGRESS;
        return Optional.of(new PvpMovePush(opponentId, toResponse(game, opponentId), terminal));
    }

    /**
     * Recheck the active player's clock in a transaction for this game. If it has expired, award
     * the opponent a rated win and return the final state for broadcast. A concurrent move can
     * invalidate the version and roll back the forfeit.
     */
    @Transactional
    public Optional<GameStateResponse> forfeitExpiredTurn(UUID gameId) {
        Game game = games.findById(gameId).orElse(null);
        if (game == null
                || game.getOpponentType() != OpponentType.HUMAN_VS_HUMAN
                || game.getStatus() != GameStatus.IN_PROGRESS
                || !isClocked(game)) {
            return Optional.empty();
        }
        Player toMove = game.getCurrentTurn();
        if (effectiveRemainingMs(game, toMove) > 0) {
            return Optional.empty(); // still has time on their clock
        }
        forfeit(game, toMove);
        // Flush before broadcasting so a concurrent update can still cancel this forfeit.
        games.flush();
        // A finished game has no legal moves, so both players see the same state.
        return Optional.of(toResponse(game, null));
    }

    /**
     * Forfeit a player whose reconnect deadline has expired. Recheck participation and game status
     * because the match may have ended during the grace period.
     */
    @Transactional
    public Optional<GameStateResponse> forfeitDisconnected(UUID gameId, UUID offenderUserId) {
        Game game = games.findById(gameId).orElse(null);
        if (game == null
                || game.getOpponentType() != OpponentType.HUMAN_VS_HUMAN
                || game.getStatus() != GameStatus.IN_PROGRESS) {
            return Optional.empty();
        }
        Player offender = sideOf(game, offenderUserId);
        if (offender == null) {
            return Optional.empty(); // not a participant, nothing to forfeit
        }
        forfeit(game, offender);
        games.flush();
        return Optional.of(toResponse(game, null));
    }

    /** Load a snapshot for the worker so it can search without holding a database connection. */
    @Transactional(readOnly = true)
    public BotReplyPlan planBotReply(UUID gameId, UUID humanId) {
        Game game = games.findById(gameId).orElse(null);
        if (game == null || game.getOpponentType() != OpponentType.HUMAN_VS_AI) {
            return new BotReplyPlan.Nothing();
        }
        if (game.getStatus() != GameStatus.IN_PROGRESS) {
            return new BotReplyPlan.GameOver(toResponse(game, humanId));
        }
        Player bot = botPlayer(game.getBotSide());
        if (bot == null || game.getCurrentTurn() != bot) {
            return new BotReplyPlan.Nothing();
        }
        return new BotReplyPlan.Reply(mapper.toState(game), game.getBotDifficulty());
    }

    /**
     * Recheck the turn before applying a background reply. An empty result tells the worker to skip
     * publishing a stale move.
     */
    @Transactional
    public Optional<GameStateResponse> applyBotReply(UUID gameId, OthelloMove move, UUID humanId) {
        Game game = games.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
        Player bot = botPlayer(game.getBotSide());
        if (game.getStatus() != GameStatus.IN_PROGRESS || bot == null || game.getCurrentTurn() != bot) {
            return Optional.empty();
        }
        try {
            applyToGame(game, move);
            games.flush();
        } catch (ObjectOptimisticLockingFailureException e) {
            return Optional.empty();
        }
        return Optional.of(toResponse(game, humanId));
    }

    /**
     * Check participation first (403), then game status and turn (409), then legality (422). This
     * keeps move validation private to the player whose turn it is.
     */
    private void authorizeMove(Game game, UUID callerId, OthelloMove move) {
        Player side = sideOf(game, callerId);
        if (side == null) {
            throw new NotAGameParticipantException(game.getId());
        }
        if (game.getStatus() != GameStatus.IN_PROGRESS) {
            throw new GameNotInProgressException(game.getId());
        }
        if (game.getCurrentTurn() != side) {
            throw new NotYourTurnException(game.getId());
        }
        // A pass is legal only when there are no placements.
        List<OthelloMove> legal = rules.getLegalMoves(mapper.toState(game));
        boolean ok = move.isPass() ? legal.isEmpty() : legal.contains(move);
        if (!ok) {
            throw new IllegalMoveException(
                    game.getId(), move.isPass() ? "illegal pass (legal moves existed)" : "square " + move.square());
        }
    }

    /** Current state of {@code gameId} as seen by {@code callerId} (their legal moves included). */
    @Transactional(readOnly = true)
    public GameStateResponse getGameState(UUID gameId, UUID callerId) {
        Game game = games.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
        return toResponse(game, callerId);
    }

    /** Returns moves in play order for replay. */
    @Transactional(readOnly = true)
    public List<MoveResponse> getMoveHistory(UUID gameId) {
        if (!games.existsById(gameId)) {
            throw new GameNotFoundException(gameId);
        }
        return moves.findByGameIdOrderByMoveNumberAsc(gameId).stream()
                .map(MoveResponse::from)
                .toList();
    }

    /** The caller's games, optionally filtered by {@code status} ({@code null} ⇒ all), newest first. */
    @Transactional(readOnly = true)
    public List<GameStateResponse> listGames(UUID callerId, GameStatus status) {
        return games.findForUser(callerId, status).stream()
                .map(game -> toResponse(game, callerId))
                .toList();
    }

    /**
     * Only the owner can discard an unfinished practice game. Delete its moves first because the
     * foreign key has no cascading delete.
     */
    @Transactional
    public void deleteGame(UUID gameId, UUID callerId) {
        Game game = games.findById(gameId).orElseThrow(() -> new GameNotFoundException(gameId));
        if (sideOf(game, callerId) == null) {
            throw new NotAGameParticipantException(game.getId());
        }
        if (game.getOpponentType() != OpponentType.HUMAN_VS_AI) {
            throw new GameNotDeletableException(game.getId(), "a multiplayer match cannot be deleted");
        }
        if (game.getStatus() != GameStatus.IN_PROGRESS) {
            throw new GameNotDeletableException(game.getId(), "a finished game cannot be deleted");
        }
        moves.deleteByGameId(gameId);
        games.delete(game);
    }

    /** Synchronous replies follow the same rules as human moves, including forced passes. */
    private void playBotReplyIfDue(Game game) {
        if (game.getOpponentType() != OpponentType.HUMAN_VS_AI
                || game.getStatus() != GameStatus.IN_PROGRESS) {
            return;
        }
        Player botPlayer = botPlayer(game.getBotSide());
        if (botPlayer == null || game.getCurrentTurn() != botPlayer) {
            return;
        }
        OthelloState state = mapper.toState(game);
        List<OthelloMove> legal = rules.getLegalMoves(state);
        OthelloMove botMove = legal.isEmpty()
                ? OthelloMove.pass()
                : botEngine.searchFor(game.getBotDifficulty()).bestMove(state);
        applyToGame(game, botMove);
    }

    /**
     * Applies one move to a managed game. The caller's transaction must cover both the snapshot
     * update and the history insert.
     */
    void applyToGame(Game game, OthelloMove move) {
        if (game.getStatus() != GameStatus.IN_PROGRESS) {
            // Resolving an ended game again would double-count the result.
            throw new GameNotInProgressException(game.getId());
        }
        OthelloState before = mapper.toState(game);
        Player mover = before.toMove();
        OthelloState after = rules.applyMove(before, move); // throws on an illegal move/pass
        int moveNumber = game.getMoveCount() + 1;

        // Charge elapsed time to the mover and start the opponent's clock at the same instant.
        if (isClocked(game)) {
            Instant now = Instant.now();
            long elapsed = Duration.between(game.getTurnStartedAt(), now).toMillis();
            long remaining = Math.max(0, bankFor(game, mover) - elapsed);
            setBankFor(game, mover, remaining);
            game.setTurnStartedAt(now);
        }

        if (move.isPass()) {
            moves.save(Move.pass(game.getId(), moveNumber, mover));
        } else {
            // Intersect the opponent's previous discs with the mover's new discs to exclude the
            // newly placed disc from the capture mask.
            long flipped = before.discs(mover.opponent()) & after.discs(mover);
            moves.save(Move.placement(game.getId(), moveNumber, mover, move.square(), flipped));
        }

        mapper.writeState(game, after);
        game.setMoveCount(moveNumber);

        if (rules.isTerminal(after)) {
            finish(game, after);
        }
    }

    private void finish(Game game, OthelloState terminal) {
        resolveOutcome(game, rules.winner(terminal));
    }

    /**
     * Records the outcome for both played finishes and forfeits. Only PvP results count toward
     * player statistics and Elo.
     */
    private void resolveOutcome(Game game, Optional<Player> winner) {
        game.setStatus(winner.map(GameService::wonStatus).orElse(GameStatus.DRAW));
        // A bot win and a draw both leave winnerId null.
        game.setWinnerId(winner.map(side -> playerId(game, side)).orElse(null));

        if (game.getOpponentType() != OpponentType.HUMAN_VS_HUMAN) {
            return;
        }

        // Read both ratings before updating either player so the order cannot affect the result.
        int blackOpponentRating = opponentRatingFor(game, Player.BLACK);
        int whiteOpponentRating = opponentRatingFor(game, Player.WHITE);
        recordResult(game, Player.BLACK, winner, blackOpponentRating);
        recordResult(game, Player.WHITE, winner, whiteOpponentRating);
    }

    /** A timeout or expired grace period awards the opponent a win regardless of disc count. */
    private void forfeit(Game game, Player offender) {
        resolveOutcome(game, Optional.of(offender.opponent()));
    }

    /** Update totals and Elo using the opponent's rating before either result was applied. */
    private void recordResult(Game game, Player side, Optional<Player> winner, int opponentRating) {
        UUID userId = playerId(game, side);
        if (userId == null) {
            return; // bot side, no User row to update
        }
        User user = users.findById(userId).orElseThrow();
        double score;
        if (winner.isEmpty()) {
            user.recordDraw();
            score = Elo.DRAW;
        } else if (winner.get() == side) {
            user.recordWin();
            score = Elo.WIN;
        } else {
            user.recordLoss();
            score = Elo.LOSS;
        }
        updateRating(game, user, opponentRating, score);
    }

    /** Save the new rating and its history entry together. */
    private void updateRating(Game game, User user, int opponentRating, double score) {
        int oldRating = user.getEloRating();
        int newRating = Elo.updatedRating(oldRating, opponentRating, score);
        user.setEloRating(newRating);
        ratings.save(new RatingHistory(user.getId(), game.getId(), oldRating, newRating));
    }

    /** PvP opponents have user accounts. The fallback reads the fixed rating on a bot game. */
    private int opponentRatingFor(Game game, Player side) {
        UUID opponentId = playerId(game, side.opponent());
        if (opponentId != null) {
            return users.findById(opponentId).orElseThrow().getEloRating();
        }
        return game.getBotRating();
    }

    private static GameStatus wonStatus(Player winner) {
        return winner == Player.BLACK ? GameStatus.BLACK_WON : GameStatus.WHITE_WON;
    }

    /** The player id seated on {@code side}, or {@code null} when that side is the bot. */
    private static UUID playerId(Game game, Player side) {
        return side == Player.BLACK ? game.getBlackPlayerId() : game.getWhitePlayerId();
    }

    /** Builds a player-specific view with legal moves and the current time left on each clock. */
    private GameStateResponse toResponse(Game game, UUID callerId) {
        return GameStateResponse.of(
                game,
                legalMovesFor(game, callerId),
                effectiveRemainingMs(game, Player.BLACK),
                effectiveRemainingMs(game, Player.WHITE));
    }

    /**
     * The square indices {@code callerId} may legally play right now, empty unless the game is
     * {@code IN_PROGRESS} and it is the caller's turn (an empty list then means they must pass).
     */
    private List<Integer> legalMovesFor(Game game, UUID callerId) {
        if (game.getStatus() != GameStatus.IN_PROGRESS) {
            return List.of();
        }
        Player side = sideOf(game, callerId);
        if (side == null || game.getCurrentTurn() != side) {
            return List.of();
        }
        return rules.getLegalMoves(mapper.toState(game)).stream().map(OthelloMove::square).toList();
    }

    /** The side {@code userId} plays in {@code game}, or {@code null} if they are not a participant. */
    private static Player sideOf(Game game, UUID userId) {
        if (userId == null) {
            return null;
        }
        if (userId.equals(game.getBlackPlayerId())) {
            return Player.BLACK;
        }
        if (userId.equals(game.getWhitePlayerId())) {
            return Player.WHITE;
        }
        return null;
    }

    /** The {@link Player} the bot plays, or {@code null} when there is no bot ({@code BotSide.NONE}). */
    private static Player botPlayer(BotSide botSide) {
        return switch (botSide) {
            case BLACK -> Player.BLACK;
            case WHITE -> Player.WHITE;
            case NONE -> null;
        };
    }

    /** Whether {@code game} runs a turn clock, true only once its banks/start have been seeded (PvP). */
    static boolean isClocked(Game game) {
        return game.getTurnStartedAt() != null
                && game.getBlackTimeMs() != null
                && game.getWhiteTimeMs() != null;
    }

    /**
     * Returns milliseconds remaining, or null for untimed games. Only the active player's clock
     * counts down, and both clocks stop when the game ends.
     */
    Long effectiveRemainingMs(Game game, Player side) {
        if (!isClocked(game)) {
            return null;
        }
        long bank = bankFor(game, side);
        if (game.getStatus() == GameStatus.IN_PROGRESS && side == game.getCurrentTurn()) {
            long elapsed = Duration.between(game.getTurnStartedAt(), Instant.now()).toMillis();
            return Math.max(0, bank - elapsed);
        }
        return bank;
    }

    /** The stored time bank for {@code side} (only meaningful on a clocked game). */
    private static long bankFor(Game game, Player side) {
        return side == Player.BLACK ? game.getBlackTimeMs() : game.getWhiteTimeMs();
    }

    /** Sets the stored time bank for {@code side}. */
    private static void setBankFor(Game game, Player side, long ms) {
        if (side == Player.BLACK) {
            game.setBlackTimeMs(ms);
        } else {
            game.setWhiteTimeMs(ms);
        }
    }
}
