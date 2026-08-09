package com.example.lotterysystem;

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
}