package dev.kplanky.othello.db;

import static org.assertj.core.api.Assertions.assertThat;

import dev.kplanky.othello.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** Verifies the Flyway history and schema on a fresh PostgreSQL database. */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FlywayMigrationTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    void baselineMigrationIsAppliedAgainstPostgres() {
        // The empty baseline still needs a successful entry in the migration history.
        String firstVersion = jdbcTemplate.queryForObject(
                "SELECT version FROM flyway_schema_history WHERE installed_rank = 1", String.class);
        assertThat(firstVersion).isEqualTo("1");

        Boolean v1Success = jdbcTemplate.queryForObject(
                "SELECT success FROM flyway_schema_history WHERE version = '1'", Boolean.class);
        assertThat(v1Success).isTrue();
    }

    @Test
    void coreSchemaMigrationIsApplied() {
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT success FROM flyway_schema_history WHERE version = '2'", Boolean.class))
                .isTrue();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT version FROM flyway_schema_history WHERE installed_rank = 2", String.class))
                .isEqualTo("2");

        assertThat(tableExists("users")).isTrue();
        assertThat(tableExists("games")).isTrue();
        assertThat(tableExists("moves")).isTrue();
        assertThat(tableExists("rating_history")).isTrue();

        assertThat(uniqueConstraintExists("uq_users_username")).isTrue();
        assertThat(uniqueConstraintExists("uq_moves_game_move_number")).isTrue();

        // gameId is indexed: the composite unique index leads with game_id, so it serves
        // WHERE game_id = ? lookups (no separate single-column index needed).
        String movesIndexDef = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE tablename = 'moves' "
                        + "AND indexname = 'uq_moves_game_move_number'",
                String.class);
        assertThat(movesIndexDef).contains("(game_id, move_number)");
    }

    private boolean tableExists(String tableName) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_name = ?",
                Integer.class,
                tableName);
        return count != null && count == 1;
    }

    private boolean uniqueConstraintExists(String constraintName) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.table_constraints "
                        + "WHERE table_schema = 'public' AND constraint_type = 'UNIQUE' "
                        + "AND constraint_name = ?",
                Integer.class,
                constraintName);
        return count != null && count == 1;
    }
}
