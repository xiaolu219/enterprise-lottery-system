package com.example.lotterysystem;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@JdbcTest
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WinningRecordUniquenessMySqlIT {

    private static final long ACTIVITY_ID = 1001L;
    private static final long WINNER_ID = 3001L;

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4.2")
                    .withDatabaseName(
                            "lottery_uniqueness_test"
                    )
                    .withUsername(
                            "lottery_test"
                    )
                    .withPassword(
                            "lottery_test_password"
                    );

    @DynamicPropertySource
    static void configureDataSource(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.datasource.url",
                MYSQL::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                MYSQL::getUsername
        );

        registry.add(
                "spring.datasource.password",
                MYSQL::getPassword
        );

        registry.add(
                "spring.datasource.driver-class-name",
                MYSQL::getDriverClassName
        );
    }

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void createLegacyTable() {
        jdbcTemplate.execute(
                "DROP TABLE IF EXISTS winning_record"
        );

        /*
         * 使用原始项目中的旧索引结构：
         * winner_id + activity_id + prize_id
         */
        jdbcTemplate.execute("""
                CREATE TABLE winning_record (
                    id BIGINT UNSIGNED
                        NOT NULL AUTO_INCREMENT,
                    activity_id BIGINT NOT NULL,
                    prize_id BIGINT NOT NULL,
                    winner_id BIGINT NOT NULL,

                    PRIMARY KEY (id),

                    UNIQUE INDEX uk_w_a_p_id (
                        winner_id,
                        activity_id,
                        prize_id
                    )
                ) ENGINE = InnoDB
                """);
    }

    @Test
    void shouldRejectSameWinnerForDifferentPrizesInSameActivity() {
        insertRecord(
                ACTIVITY_ID,
                2001L,
                WINNER_ID
        );

        applyMigration();

        assertThrows(
                DuplicateKeyException.class,
                () -> insertRecord(
                        ACTIVITY_ID,
                        2002L,
                        WINNER_ID
                )
        );

        assertEquals(
                1,
                countByActivityAndWinner(
                        ACTIVITY_ID,
                        WINNER_ID
                )
        );

        assertEquals(
                "activity_id,winner_id",
                findUniqueIndexColumns()
        );
    }

    @Test
    void shouldAllowSameWinnerInDifferentActivities() {
        applyMigration();

        insertRecord(
                1001L,
                2001L,
                WINNER_ID
        );

        insertRecord(
                1002L,
                2001L,
                WINNER_ID
        );

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM winning_record
                WHERE winner_id = ?
                """,
                Integer.class,
                WINNER_ID
        );

        assertEquals(2, count);
    }

    @Test
    void shouldRejectMigrationWhenLegacyDuplicatesExist() {
        /*
         * 旧索引允许同一个人在同一活动中，
         * 获得两个不同奖品。
         */
        insertRecord(
                ACTIVITY_ID,
                2001L,
                WINNER_ID
        );

        insertRecord(
                ACTIVITY_ID,
                2002L,
                WINNER_ID
        );

        assertEquals(
                2,
                countByActivityAndWinner(
                        ACTIVITY_ID,
                        WINNER_ID
                )
        );

        /*
         * 历史数据存在冲突时，
         * 添加新唯一索引必须失败，
         * 避免数据库静默保留脏数据。
         */
        assertThrows(
                DataAccessException.class,
                this::applyMigration
        );
    }

    private void insertRecord(
            long activityId,
            long prizeId,
            long winnerId) {

        jdbcTemplate.update(
                """
                INSERT INTO winning_record(
                    activity_id,
                    prize_id,
                    winner_id
                )
                VALUES (?, ?, ?)
                """,
                activityId,
                prizeId,
                winnerId
        );
    }

    private int countByActivityAndWinner(
            long activityId,
            long winnerId) {

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM winning_record
                WHERE activity_id = ?
                  AND winner_id = ?
                """,
                Integer.class,
                activityId,
                winnerId
        );

        return count == null ? 0 : count;
    }

    private String findUniqueIndexColumns() {
        return jdbcTemplate.queryForObject(
                """
                SELECT GROUP_CONCAT(
                    column_name
                    ORDER BY seq_in_index
                    SEPARATOR ','
                )
                FROM information_schema.statistics
                WHERE table_schema = DATABASE()
                  AND table_name = 'winning_record'
                  AND index_name = 'uk_activity_winner'
                """,
                String.class
        );
    }

    private void applyMigration() {
        ClassPathResource migration =
                new ClassPathResource(
                        "db/migration/" +
                        "V002__enforce_one_winner_per_activity.sql"
                );

        try (Connection connection =
                     dataSource.getConnection()) {

            ScriptUtils.executeSqlScript(
                    connection,
                    migration
            );

        } catch (SQLException e) {
            throw new IllegalStateException(
                    "无法取得迁移测试数据库连接",
                    e
            );
        }
    }
}