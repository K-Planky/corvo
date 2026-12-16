package dev.kplanky.othello.repository;

import dev.kplanky.othello.domain.RatingHistory;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RatingHistoryRepository extends JpaRepository<RatingHistory, UUID> {

    /** Returns the user's rating history in chronological order. */
    List<RatingHistory> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
