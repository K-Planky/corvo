package dev.kplanky.othello.leaderboard;

import dev.kplanky.othello.repository.UserRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Maps the ranks and percentiles computed by {@link UserRepository#findLeaderboard()} to public
 * entries.
 */
@Service
public class LeaderboardService {

    private final UserRepository users;

    public LeaderboardService(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<LeaderboardEntry> leaderboard() {
        return users.findLeaderboard().stream().map(LeaderboardEntry::from).toList();
    }
}
