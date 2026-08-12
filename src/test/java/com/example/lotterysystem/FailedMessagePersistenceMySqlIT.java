package com.example.lotterysystem;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.core.io.ClassPathResource;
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

import static org.junit.jupiter.api.Assertions.assertEquals;

@Testcontainers
@JdbcTest
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FailedMessagePersistenceMySqlIT {

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4.2")
                    .withDatabaseName(
                            "failed_message_test"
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
    void prepareDatabase() {
        jdbcTemplate.execute(
                "DROP TABLE IF EXISTS failed_message"
        );

        applyMigration();
    }

    @Test
    void shouldPersistDuplicateMessageOnlyOnce() {
        insertIgnore(
                "message-1001",
                "{\"version\":1}"
        );

        insertIgnore(
                "message-1001",
                "{\"version\":2}"
        );

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM failed_message
                WHERE message_id = ?
                """,
                Integer.class,
                "message-1001"
        );

        String storedPayload =
                jdbcTemplate.queryForObject(
                        """
                        SELECT message_data
                        FROM failed_message
                        WHERE message_id = ?
                        """,
                        String.class,
                        "message-1001"
                );

        assertEquals(1, count);

        /*
         * 重复投递不能覆盖第一次保存的原始消息。
         */
        assertEquals(
                "{\"version\":1}",
                storedPayload
        );
    }

    @Test
    void shouldPersistDifferentMessagesSeparately() {
        insertIgnore(
                "message-1001",
                "{\"activityId\":1001}"
        );

        insertIgnore(
                "message-1002",
                "{\"activityId\":1002}"
        );

        Integer count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM failed_message
                """,
                Integer.class
        );

        assertEquals(2, count);
    }

    @Test
    void shouldCreatePendingStatusAndUniqueIndex() {
        insertIgnore(
                "message-1001",
                "{\"activityId\":1001}"
        );

        String status =
                jdbcTemplate.queryForObject(
                        """
                        SELECT status
                        FROM failed_message
                        WHERE message_id = ?
                        """,
                        String.class,
                        "message-1001"
                );

        Integer retryCount =
                jdbcTemplate.queryForObject(
                        """
                        SELECT retry_count
                        FROM failed_message
                        WHERE message_id = ?
                        """,
                        Integer.class,
                        "message-1001"
                );

        String uniqueColumn =
                jdbcTemplate.queryForObject(
                        """
                        SELECT GROUP_CONCAT(
                            column_name
                            ORDER BY seq_in_index
                        )
                        FROM information_schema.statistics
                        WHERE table_schema = DATABASE()
                          AND table_name = 'failed_message'
                          AND index_name =
                              'uk_failed_message_id'
                        """,
                        String.class
                );

        assertEquals("PENDING", status);
        assertEquals(0, retryCount);
        assertEquals("message_id", uniqueColumn);
    }

    private void insertIgnore(
            String messageId,
            String messageData) {

        jdbcTemplate.update(
                """
                INSERT INTO failed_message (
                    message_id,
                    message_data,
                    status,
                    retry_count,
                    created_time,
                    updated_time
                )
                VALUES (?, ?, 'PENDING', 0, NOW(), NOW())
                ON DUPLICATE KEY UPDATE
                    updated_time = updated_time
                """,
                messageId,
                messageData
        );
    }

    private void applyMigration() {
        ClassPathResource migration =
                new ClassPathResource(
                        "db/migration/" +
                        "V003__create_failed_message.sql"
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