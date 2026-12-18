package dev.kplanky.othello.repository;

import dev.kplanky.othello.domain.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    boolean existsByUsername(String username);

    Optional<User> findByUsername(String username);

    boolean existsByIdAndUsernameIsNotNull(UUID id);

    /**
     * Rank all players with recorded results before taking the top 100. With ratings in descending
     * order, {@code PERCENT_RANK()} assigns zero to the leaders. Invert that value so the top
     * percentile is 100.
     */
    @Query(
            value =
                    """
                    SELECT username                                                   AS username,
                           elo_rating                                                 AS rating,
                           RANK()         OVER (ORDER BY elo_rating DESC)             AS rank,
                           (1 - PERCENT_RANK() OVER (ORDER BY elo_rating DESC)) * 100 AS percentile
                    FROM users
                    WHERE username IS NOT NULL AND games_played > 0
                    ORDER BY elo_rating DESC
                    LIMIT 100
                    """,
            nativeQuery = true)
    List<LeaderboardRow> findLeaderboard();
}
