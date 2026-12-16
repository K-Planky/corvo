package dev.kplanky.othello.repository;

import dev.kplanky.othello.domain.Move;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MoveRepository extends JpaRepository<Move, UUID> {

    /** The unique index on {@code (game_id, move_number)} also supports ordered replay. */
    List<Move> findByGameIdOrderByMoveNumberAsc(UUID gameId);

    /** Delete the moves before their game because the foreign key has no cascading delete. */
    long deleteByGameId(UUID gameId);
}
