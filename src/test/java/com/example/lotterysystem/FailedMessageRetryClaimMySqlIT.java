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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
@JdbcTest
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class FailedMessageRetryClaimMySqlIT {

    private static final int CONCURRENT_WORKERS = 16;
    private static final int MAX_RETRY_COUNT = 3;

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4.2")
                    .withDatabaseName(
                            "failed_message_claim_test"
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

        /*
         * 并发测试使用16个工作线程，
         * 将连接池上限设置得略高一些。
         */
        registry.add(
                "spring.datasource.hikari.maximum-pool-size",
                () -> 20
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
    void shouldAllowOnlyOneConcurrentRetryClaim()
            throws Exception {

        insertFailedMessage(
                "message-1001",
                "PENDING",
                0
        );

        ExecutorService executor =
                Executors.newFixedThreadPool(
                        CONCURRENT_WORKERS
                );

        CountDownLatch ready =
                new CountDownLatch(
                        CONCURRENT_WORKERS
                );

        CountDownLatch start =
                new CountDownLatch(1);

        List<Future<Integer>> futures =
                new ArrayList<>();

        try {
            for (int index = 0;
                 index < CONCURRENT_WORKERS;
                 index++) {

                futures.add(
                        executor.submit(() -> {
                            ready.countDown();

                            if (!start.await(
                                    10,
                                    TimeUnit.SECONDS
                            )) {
                                throw new IllegalStateException(
                                        "等待并发启动超时"
                                );
                            }

                            return claimForRetry(
                                    "message-1001"
                            );
                        })
                );
            }

            assertTrue(
                    ready.await(
                            10,
                            TimeUnit.SECONDS
                    ),
                    "并发线程未全部准备完成"
            );

            start.countDown();

            int successfulClaims = 0;

            for (Future<Integer> future : futures) {
                successfulClaims +=
                        future.get(
                                15,
                                TimeUnit.SECONDS
                        );
            }

            /*
             * 条件更新：
             *
             * WHERE status = 'PENDING'
             *
             * 使16个并发线程中只能有一个更新成功。
             */
            assertEquals(
                    1,
                    successfulClaims
            );

        } finally {
            executor.shutdownNow();
        }

        assertEquals(
                "RETRYING",
                queryStatus("message-1001")
        );

        assertEquals(
                1,
                queryRetryCount("message-1001")
        );
    }

    @Test
    void shouldReturnToPendingWhenFailureIsBelowLimit() {
        insertFailedMessage(
                "message-1001",
                "RETRYING",
                1
        );

        int updated =
                markRetryFailure(
                        "message-1001",
                        "RabbitMQ unavailable"
                );

        assertEquals(1, updated);

        assertEquals(
                "PENDING",
                queryStatus("message-1001")
        );

        assertEquals(
                1,
                queryRetryCount("message-1001")
        );

        assertEquals(
                "RabbitMQ unavailable",
                queryLastError("message-1001")
        );
    }

    @Test
    void shouldBecomeFailedAtRetryLimit() {
        insertFailedMessage(
                "message-1001",
                "RETRYING",
                MAX_RETRY_COUNT
        );

        int updated =
                markRetryFailure(
                        "message-1001",
                        "permanent failure"
                );

        assertEquals(1, updated);

        assertEquals(
                "FAILED",
                queryStatus("message-1001")
        );

        assertEquals(
                MAX_RETRY_COUNT,
                queryRetryCount("message-1001")
        );

        assertEquals(
                "permanent failure",
                queryLastError("message-1001")
        );
    }

    @Test
    void shouldHandleMessageReturnedToDeadLetterQueue() {
        insertFailedMessage(
                "message-below-limit",
                "REQUEUED",
                2
        );

        insertFailedMessage(
                "message-at-limit",
                "REQUEUED",
                3
        );

        assertEquals(
                1,
                markReturnedToDeadLetter(
                        "message-below-limit",
                        "{\"attempt\":2}"
                )
        );

        assertEquals(
                1,
                markReturnedToDeadLetter(
                        "message-at-limit",
                        "{\"attempt\":3}"
                )
        );

        assertEquals(
                "PENDING",
                queryStatus(
                        "message-below-limit"
                )
        );

        assertEquals(
                "FAILED",
                queryStatus(
                        "message-at-limit"
                )
        );

        assertEquals(
                "Message returned to dead-letter queue",
                queryLastError(
                        "message-at-limit"
                )
        );
    }

    private int claimForRetry(
            String messageId) {

        return jdbcTemplate.update(
                """
                UPDATE failed_message
                SET
                    status = 'RETRYING',
                    retry_count = retry_count + 1,
                    updated_time = NOW()
                WHERE message_id = ?
                  AND status = 'PENDING'
                  AND retry_count < ?
                """,
                messageId,
                MAX_RETRY_COUNT
        );
    }

    private int markRetryFailure(
            String messageId,
            String lastError) {

        return jdbcTemplate.update(
                """
                UPDATE failed_message
                SET
                    status = CASE
                        WHEN retry_count >= ?
                            THEN 'FAILED'
                        ELSE 'PENDING'
                    END,
                    last_error = ?,
                    updated_time = NOW()
                WHERE message_id = ?
                  AND status = 'RETRYING'
                """,
                MAX_RETRY_COUNT,
                lastError,
                messageId
        );
    }

    private int markReturnedToDeadLetter(
            String messageId,
            String messageData) {

        return jdbcTemplate.update(
                """
                UPDATE failed_message
                SET
                    message_data = ?,
                    status = CASE
                        WHEN retry_count >= ?
                            THEN 'FAILED'
                        ELSE 'PENDING'
                    END,
                    last_error =
                        'Message returned to dead-letter queue',
                    updated_time = NOW()
                WHERE message_id = ?
                  AND status IN (
                      'REQUEUED',
                      'RETRYING'
                  )
                """,
                messageData,
                MAX_RETRY_COUNT,
                messageId
        );
    }

    private void insertFailedMessage(
            String messageId,
            String status,
            int retryCount) {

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
                VALUES (?, ?, ?, ?, NOW(), NOW())
                """,
                messageId,
                """
                {
                  "messageId": "message-1001",
                  "messageData": "{}"
                }
                """,
                status,
                retryCount
        );
    }

    private String queryStatus(
            String messageId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT status
                FROM failed_message
                WHERE message_id = ?
                """,
                String.class,
                messageId
        );
    }

    private int queryRetryCount(
            String messageId) {

        Integer retryCount =
                jdbcTemplate.queryForObject(
                        """
                        SELECT retry_count
                        FROM failed_message
                        WHERE message_id = ?
                        """,
                        Integer.class,
                        messageId
                );

        return retryCount == null
                ? 0
                : retryCount;
    }

    private String queryLastError(
            String messageId) {

        return jdbcTemplate.queryForObject(
                """
                SELECT last_error
                FROM failed_message
                WHERE message_id = ?
                """,
                String.class,
                messageId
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