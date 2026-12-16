package dev.kplanky.othello.repository;

import dev.kplanky.othello.domain.Game;
import dev.kplanky.othello.domain.GameStatus;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GameRepository extends JpaRepository<Game, UUID> {

    /** Returns the user's games by most recent update. A null status includes all games. */
    @Query("select g from Game g where (g.blackPlayerId = :userId or g.whitePlayerId = :userId) "
            + "and (:status is null or g.status = :status) order by g.updatedAt desc")
    List<Game> findForUser(@Param("userId") UUID userId, @Param("status") GameStatus status);

    /** Checks game topic access without loading the game. Missing games return false. */
    @Query("select count(g) > 0 from Game g where g.id = :gameId "
            + "and (g.blackPlayerId = :userId or g.whitePlayerId = :userId)")
    boolean isParticipant(@Param("gameId") UUID gameId, @Param("userId") UUID userId);

    /**
     * Find timeout candidates by ID so the sweep can recheck each clock in a separate transaction.
     */
    @Query("select g.id from Game g where g.status = dev.kplanky.othello.domain.GameStatus.IN_PROGRESS "
            + "and g.opponentType = dev.kplanky.othello.domain.OpponentType.HUMAN_VS_HUMAN "
            + "and g.turnStartedAt is not null")
    List<UUID> findActiveClockedPvpGameIds();

    /** Find live matches that need a grace period when the user's last session disconnects. */
    @Query("select g.id from Game g where g.status = dev.kplanky.othello.domain.GameStatus.IN_PROGRESS "
            + "and g.opponentType = dev.kplanky.othello.domain.OpponentType.HUMAN_VS_HUMAN "
            + "and (g.blackPlayerId = :userId or g.whitePlayerId = :userId)")
    List<UUID> findActivePvpGameIdsForUser(@Param("userId") UUID userId);
}
