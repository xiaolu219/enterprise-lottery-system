package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.RedisUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@DataRedisTest
@Import(RedisUtil.class)
class RedisCompareAndDeleteIT {

    private static final int REDIS_PORT = 6379;

    private static final String KEY =
            "TEST_VERIFICATION_CODE_13812345678";

    private static final String CODE =
            "1234";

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

    @Autowired
    private RedisUtil redisUtil;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @AfterEach
    void cleanRedis() {
        redisTemplate.delete(KEY);
    }

    @Test
    void compareAndDeleteShouldDeleteMatchingValue() {
        redisTemplate.opsForValue().set(
                KEY,
                CODE
        );

        boolean result =
                redisUtil.compareAndDelete(
                        KEY,
                        CODE
                );

        assertTrue(result);

        assertNull(
                redisTemplate.opsForValue().get(KEY)
        );
    }

    @Test
    void compareAndDeleteShouldKeepValueWhenExpectedValueIsWrong() {
        redisTemplate.opsForValue().set(
                KEY,
                CODE
        );

        boolean result =
                redisUtil.compareAndDelete(
                        KEY,
                        "9999"
                );

        assertFalse(result);

        assertEquals(
                CODE,
                redisTemplate.opsForValue().get(KEY)
        );
    }

    @Test
    void compareAndDeleteShouldOnlyConsumeCodeOnce() {
        redisTemplate.opsForValue().set(
                KEY,
                CODE
        );

        boolean firstResult =
                redisUtil.compareAndDelete(
                        KEY,
                        CODE
                );

        boolean secondResult =
                redisUtil.compareAndDelete(
                        KEY,
                        CODE
                );

        assertTrue(firstResult);
        assertFalse(secondResult);

        assertNull(
                redisTemplate.opsForValue().get(KEY)
        );
    }

    @Test
    void concurrentConsumersShouldOnlyAllowOneSuccess()
            throws Exception {

        int workerCount = 16;

        redisTemplate.opsForValue().set(
                KEY,
                CODE
        );

        ExecutorService executor =
                Executors.newFixedThreadPool(
                        workerCount
                );

        CountDownLatch ready =
                new CountDownLatch(workerCount);

        CountDownLatch start =
                new CountDownLatch(1);

        List<Future<Boolean>> futures =
                new ArrayList<>();

        try {
            for (int index = 0;
                 index < workerCount;
                 index++) {

                futures.add(
                        executor.submit(() -> {
                            ready.countDown();

                            boolean started =
                                    start.await(
                                            5,
                                            TimeUnit.SECONDS
                                    );

                            if (!started) {
                                return false;
                            }

                            return redisUtil
                                    .compareAndDelete(
                                            KEY,
                                            CODE
                                    );
                        })
                );
            }

            assertTrue(
                    ready.await(
                            5,
                            TimeUnit.SECONDS
                    ),
                    "并发线程没有按时准备完成"
            );

            start.countDown();

            long successCount = 0;

            for (Future<Boolean> future : futures) {
                if (future.get(
                        5,
                        TimeUnit.SECONDS
                )) {
                    successCount++;
                }
            }

            assertEquals(
                    1L,
                    successCount,
                    "同一验证码并发消费应只有一次成功"
            );

            assertNull(
                    redisTemplate
                            .opsForValue()
                            .get(KEY)
            );
        } finally {
            start.countDown();
            executor.shutdownNow();

            assertTrue(
                    executor.awaitTermination(
                            5,
                            TimeUnit.SECONDS
                    ),
                    "并发测试线程池未正常关闭"
            );
        }
    }
}