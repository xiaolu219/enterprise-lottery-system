package com.example.lotterysystem;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@DataRedisTest
class RedisInfrastructureIT {

    private static final int REDIS_PORT = 6379;

    private static final String READ_KEY =
            "it:lottery:redis:read";

    private static final String OVERWRITE_KEY =
            "it:lottery:redis:overwrite";

    private static final String EXPIRE_KEY =
            "it:lottery:redis:expire";

    private static final String DELETE_KEY =
            "it:lottery:redis:delete";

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
    private StringRedisTemplate redisTemplate;

    @AfterEach
    void cleanKeys() {
        redisTemplate.delete(
                List.of(
                        READ_KEY,
                        OVERWRITE_KEY,
                        EXPIRE_KEY,
                        DELETE_KEY
                )
        );
    }

    @Test
    void shouldWriteAndReadValue() {
        redisTemplate.opsForValue().set(
                READ_KEY,
                "activity-1001"
        );

        String value =
                redisTemplate.opsForValue().get(READ_KEY);

        assertEquals("activity-1001", value);
    }

    @Test
    void shouldOverwriteExistingValue() {
        redisTemplate.opsForValue().set(
                OVERWRITE_KEY,
                "RUNNING"
        );

        redisTemplate.opsForValue().set(
                OVERWRITE_KEY,
                "COMPLETED"
        );

        String value =
                redisTemplate.opsForValue()
                        .get(OVERWRITE_KEY);

        assertEquals("COMPLETED", value);
    }

    @Test
    void shouldApplyExpiration() {
        redisTemplate.opsForValue().set(
                EXPIRE_KEY,
                "temporary",
                Duration.ofSeconds(30)
        );

        Long ttl = redisTemplate.getExpire(
                EXPIRE_KEY,
                TimeUnit.SECONDS
        );

        assertNotNull(ttl);
        assertTrue(
                ttl > 0 && ttl <= 30,
                "Redis TTL 应在 1 到 30 秒之间，实际值：" + ttl
        );
    }

    @Test
    void shouldDeleteCachedValue() {
        redisTemplate.opsForValue().set(
                DELETE_KEY,
                "cached-value"
        );

        Boolean deleted =
                redisTemplate.delete(DELETE_KEY);

        assertEquals(Boolean.TRUE, deleted);
        assertNull(
                redisTemplate.opsForValue()
                        .get(DELETE_KEY)
        );
    }
}
