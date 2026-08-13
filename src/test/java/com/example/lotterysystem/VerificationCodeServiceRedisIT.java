package com.example.lotterysystem;
import com.example.lotterysystem.dao.mapper.UserMapper;
import com.example.lotterysystem.common.utils.MailUtil;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.common.utils.SMSUtil;
import com.example.lotterysystem.service.impl.VerificationCodeServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@DataRedisTest
@Import({RedisUtil.class, VerificationCodeServiceImpl.class})
class VerificationCodeServiceRedisIT {

    private static final int REDIS_PORT = 6379;

    private static final String PHONE =
            "13800138000";

    private static final String CODE =
            "1234";

    private static final String REDIS_KEY =
            "VERIFICATION_CODE_" + PHONE;

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(
                    DockerImageName.parse(
                            "redis:7.2.5-alpine"
                    )
            ).withExposedPorts(REDIS_PORT);

    @DynamicPropertySource
    static void configureRedis(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.data.redis.host",
                REDIS::getHost
        );

        registry.add(
                "spring.data.redis.port",
                () -> REDIS.getMappedPort(REDIS_PORT)
        );

        registry.add(
                "spring.data.redis.password",
                () -> ""
        );

        registry.add(
                "spring.data.redis.timeout",
                () -> "2s"
        );
    }

    @MockBean
    private SMSUtil smsUtil;

    @MockBean
    private MailUtil mailUtil;

    @MockBean
    private UserMapper userMapper;

    @Autowired
    private VerificationCodeServiceImpl
            verificationCodeService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @AfterEach
    void cleanRedis() {
        redisTemplate.delete(REDIS_KEY);
    }

    @Test
    void expiredVerificationCodeShouldNotBeConsumed()
            throws InterruptedException {

        // 1. Write verification code with 1-second TTL
        redisTemplate.opsForValue().set(
                REDIS_KEY,
                CODE,
                1,
                TimeUnit.SECONDS
        );

        // 2. Poll until key expires (max 5s)
        long deadline =
                System.currentTimeMillis() + 5000;

        while (redisTemplate
                .opsForValue()
                .get(REDIS_KEY) != null
                && System.currentTimeMillis()
                        < deadline) {

            Thread.sleep(200);
        }

        // 3. Confirm key is gone
        assertNull(
                redisTemplate
                        .opsForValue()
                        .get(REDIS_KEY)
        );

        // 4. Expired code MUST NOT be consumable
        boolean result =
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                PHONE,
                                CODE
                        );

        assertFalse(
                result,
                "过期的验证码应无法被消费"
        );
    }

    @Test
    void exactlyOneConcurrentConsumerShouldConsumeVerificationCode()
            throws Exception {

        // 1. Write verification code to Redis (60s TTL, same as production)
        redisTemplate.opsForValue().set(
                REDIS_KEY,
                CODE,
                60,
                TimeUnit.SECONDS
        );

        // 2. Prepare concurrent execution infrastructure
        int participantCount = 100;
        ExecutorService executor =
                Executors.newFixedThreadPool(participantCount);
        CountDownLatch readyLatch =
                new CountDownLatch(participantCount);
        CountDownLatch startGate =
                new CountDownLatch(1);
        int successCount = 0;
        int rejectedCount = 0;

        List<Future<Boolean>> futures = new ArrayList<>();

        long startTime = System.currentTimeMillis();

        try {
            // 3. Create all tasks
            for (int i = 0; i < participantCount; i++) {
                Callable<Boolean> task = () -> {
                    readyLatch.countDown();
                    startGate.await();
                    return verificationCodeService
                            .verifyAndConsumeVerificationCode(
                                    PHONE,
                                    CODE
                            );
                };
                futures.add(executor.submit(task));
            }

            // 4. Wait for all tasks to be ready
            boolean allReady = readyLatch.await(
                    10, TimeUnit.SECONDS);
            assertTrue(allReady,
                    "All tasks must signal ready within timeout");

            // 5. Release all tasks simultaneously
            startGate.countDown();

            // 6. Collect results from every future
            for (Future<Boolean> future : futures) {
                boolean result = future.get(
                        30, TimeUnit.SECONDS);
                if (result) {
                    successCount++;
                } else {
                    rejectedCount++;
                }
            }
        } finally {
            executor.shutdownNow();
        }

        long duration = System.currentTimeMillis() - startTime;

        // 7. Assert correctness invariants
        assertEquals(1, successCount,
                "Exactly one thread must consume the code");
        assertEquals(participantCount - 1, rejectedCount,
                "All other threads must be rejected");

        assertEquals(participantCount, successCount + rejectedCount,
                "Every task must complete without exception");

        // 8. Assert Redis key is gone after consumption
        assertNull(
                redisTemplate.opsForValue().get(REDIS_KEY),
                "Verification code key must not exist after "
                        + "successful consumption"
        );

        System.out.printf(
                "=== Verification Code Concurrent Test ===%n"
                        + "Participants: %d%n"
                        + "Success: %d%n"
                        + "Rejected: %d%n"
                        + "Duration: %d ms%n",
                participantCount,
                successCount,
                rejectedCount,
                duration
        );
    }

    @Test
    void exactlyOneConsumerPerRoundShouldSucceedUnderRepeatedConcurrency()
            throws Exception {

        int participantCount = 100;
        int roundCount = 20;
        int totalAttempts = participantCount * roundCount;

        int totalSuccess = 0;
        int totalRejected = 0;
        int failedRounds = 0;
        int totalDuplicateConsumption = 0;

        ExecutorService executor =
                Executors.newFixedThreadPool(participantCount);

        long startTime = System.currentTimeMillis();

        try {
            for (int round = 1; round <= roundCount; round++) {
                // 1. Re-write a fresh valid verification code
                redisTemplate.opsForValue().set(
                        REDIS_KEY,
                        CODE,
                        60,
                        TimeUnit.SECONDS
                );

                // 2. Create fresh per-round concurrency infrastructure
                CountDownLatch readyLatch =
                        new CountDownLatch(participantCount);
                CountDownLatch startGate =
                        new CountDownLatch(1);
                List<Future<Boolean>> futures =
                        new ArrayList<>();

                int roundSuccess = 0;
                int roundRejected = 0;

                // 3. Submit all tasks for this round
                for (int i = 0; i < participantCount; i++) {
                    Callable<Boolean> task = () -> {
                        readyLatch.countDown();
                        startGate.await();
                        return verificationCodeService
                                .verifyAndConsumeVerificationCode(
                                        PHONE,
                                        CODE
                                );
                    };
                    futures.add(executor.submit(task));
                }

                // 4. Wait until all tasks are ready
                boolean allReady = readyLatch.await(
                        10, TimeUnit.SECONDS);
                assertTrue(allReady,
                        "Round " + round
                                + ": all tasks must signal ready within timeout");

                // 5. Release all tasks simultaneously
                startGate.countDown();

                // 6. Collect real results from every future
                for (Future<Boolean> future : futures) {
                    boolean result = future.get(
                            30, TimeUnit.SECONDS);
                    if (result) {
                        roundSuccess++;
                    } else {
                        roundRejected++;
                    }
                }

                // 7. Compute real statistics BEFORE assertions
                boolean roundFailed =
                        roundSuccess != 1
                                || roundRejected != participantCount - 1;

                if (roundFailed) {
                    failedRounds++;
                }

                int roundDuplicateConsumption =
                        Math.max(0, roundSuccess - 1);

                totalDuplicateConsumption +=
                        roundDuplicateConsumption;

                totalSuccess += roundSuccess;
                totalRejected += roundRejected;

                // 8. Per-round assertions
                assertEquals(1, roundSuccess,
                        "Round " + round
                                + ": exactly one consumer must succeed");
                assertEquals(participantCount - 1, roundRejected,
                        "Round " + round
                                + ": all other consumers must be rejected");
                assertEquals(participantCount,
                        roundSuccess + roundRejected,
                        "Round " + round
                                + ": every task must complete without exception");
                assertNull(
                        redisTemplate.opsForValue().get(REDIS_KEY),
                        "Round " + round
                                + ": verification code key must not exist "
                                + "after successful consumption"
                );
            }
        } finally {
            executor.shutdownNow();
        }

        long duration = System.currentTimeMillis() - startTime;

        // 9. Final cumulative assertions
        assertEquals(roundCount, totalSuccess,
                "Total success must equal number of rounds");
        assertEquals(totalAttempts - roundCount, totalRejected,
                "Total rejected must equal attempts minus rounds");
        assertEquals(totalAttempts, totalSuccess + totalRejected,
                "Every attempt must complete without exception");
        assertEquals(0, failedRounds,
                "No round may fail the exactly-one invariant");
        assertEquals(0, totalDuplicateConsumption,
                "No duplicate consumption may occur across all rounds");

        // 10. Print real experimental data
        System.out.printf(
                "=== Verification Code Repeated Concurrent Test ===%n"
                        + "Rounds: %d%n"
                        + "Participants per round: %d%n"
                        + "Total attempts: %d%n"
                        + "Total success: %d%n"
                        + "Total rejected: %d%n"
                        + "Failed rounds: %d%n"
                        + "Duplicate consumption: %d%n"
                        + "Duration: %d ms%n",
                roundCount,
                participantCount,
                totalAttempts,
                totalSuccess,
                totalRejected,
                failedRounds,
                totalDuplicateConsumption,
                duration
        );
    }
}
