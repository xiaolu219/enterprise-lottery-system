package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.dao.mapper.WinningRecordMapper;
import com.example.lotterysystem.service.DrawPrizeService;
import com.example.lotterysystem.service.activitystatus.ActivityStatusManager;
import com.example.lotterysystem.service.mq.MqReceiver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@Testcontainers
@DataRedisTest
@Import(RedisUtil.class)
class MqReceiverIdempotencyRedisIT {

    private static final int REDIS_PORT = 6379;
    private static final int CONSUMER_COUNT = 16;

    private static final String IDEMPOTENCY_KEY =
            "LOTTERY_DRAW_1001_2001";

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
                "spring.data.redis.timeout",
                () -> "2s"
        );
    }

    @Autowired
    private RedisUtil redisUtil;

    @Autowired
    private StringRedisTemplate redisTemplate;

    private MqReceiver receiver;
    private DrawPrizeService drawPrizeService;
    private ActivityStatusManager activityStatusManager;
    private ThreadPoolTaskExecutor taskExecutor;
    private ActivityPrizeMapper activityPrizeMapper;
    private WinningRecordMapper winningRecordMapper;

    @BeforeEach
    void setUp() {
        redisTemplate.delete(IDEMPOTENCY_KEY);

        receiver = new MqReceiver();

        drawPrizeService =
                mock(DrawPrizeService.class);

        activityStatusManager =
                mock(ActivityStatusManager.class);

        taskExecutor =
                mock(ThreadPoolTaskExecutor.class);

        activityPrizeMapper =
                mock(ActivityPrizeMapper.class);

        winningRecordMapper =
                mock(WinningRecordMapper.class);

        ReflectionTestUtils.setField(
                receiver,
                "drawPrizeService",
                drawPrizeService
        );

        ReflectionTestUtils.setField(
                receiver,
                "activityStatusManager",
                activityStatusManager
        );

        ReflectionTestUtils.setField(
                receiver,
                "threadPoolTaskExecutor",
                taskExecutor
        );

        ReflectionTestUtils.setField(
                receiver,
                "activityPrizeMapper",
                activityPrizeMapper
        );

        ReflectionTestUtils.setField(
                receiver,
                "winningRecordMapper",
                winningRecordMapper
        );

        ReflectionTestUtils.setField(
                receiver,
                "redisUtil",
                redisUtil
        );

        when(drawPrizeService
                .checkDrawPrizeParam(any()))
                .thenReturn(true);

        when(drawPrizeService
                .saveWinnerRecords(any()))
                .thenReturn(List.of());
    }

    @AfterEach
    void cleanUp() {
        redisTemplate.delete(IDEMPOTENCY_KEY);
    }

    @Test
    void shouldAllowOnlyOneConcurrentConsumer()
            throws Exception {

        ExecutorService executor =
                Executors.newFixedThreadPool(
                        CONSUMER_COUNT
                );

        CountDownLatch ready =
                new CountDownLatch(CONSUMER_COUNT);

        CountDownLatch start =
                new CountDownLatch(1);

        List<Future<Void>> futures =
                new ArrayList<>();

        try {
            for (int index = 0;
                 index < CONSUMER_COUNT;
                 index++) {

                String messageId =
                        "message-" + index;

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

                            receiver.process(
                                    drawMessage(messageId)
                            );

                            return null;
                        })
                );
            }

            assertTrue(
                    ready.await(
                            10,
                            TimeUnit.SECONDS
                    ),
                    "消费者线程未全部准备完成"
            );

            start.countDown();

            for (Future<Void> future : futures) {
                future.get(
                        15,
                        TimeUnit.SECONDS
                );
            }

        } finally {
            executor.shutdownNow();
        }

        verify(drawPrizeService, times(1))
                .checkDrawPrizeParam(any());

        verify(activityStatusManager, times(1))
                .handlerEvent(any());

        verify(drawPrizeService, times(1))
                .saveWinnerRecords(any());

        verify(taskExecutor, times(1))
                .execute(any(Runnable.class));

        String lockOwner =
                redisTemplate.opsForValue()
                        .get(IDEMPOTENCY_KEY);

        assertNotNull(lockOwner);
        assertTrue(lockOwner.startsWith("message-"));

        Long ttl =
                redisTemplate.getExpire(
                        IDEMPOTENCY_KEY,
                        TimeUnit.SECONDS
                );

        assertNotNull(ttl);
        assertTrue(
                ttl > 0 && ttl <= 604800,
                "幂等键TTL应不超过7天，实际值：" + ttl
        );
    }

    @Test
    void shouldReleaseKeyAfterFailureAndAllowRetry()
            throws Exception {

        RuntimeException simulatedFailure =
                new RuntimeException(
                        "simulated processing failure"
                );

        doThrow(simulatedFailure)
                .doNothing()
                .when(activityStatusManager)
                .handlerEvent(any());

        RuntimeException thrown =
                assertThrows(
                        RuntimeException.class,
                        () -> receiver.process(
                                drawMessage(
                                        "message-first"
                                )
                        )
                );

        assertSame(simulatedFailure, thrown);

        assertFalse(
                Boolean.TRUE.equals(
                        redisTemplate.hasKey(
                                IDEMPOTENCY_KEY
                        )
                ),
                "处理失败后必须释放幂等键"
        );

        receiver.process(
                drawMessage("message-retry")
        );

        verify(drawPrizeService, times(2))
                .checkDrawPrizeParam(any());

        verify(activityStatusManager, times(2))
                .handlerEvent(any());

        verify(drawPrizeService, times(1))
                .saveWinnerRecords(any());

        assertEquals(
                "message-retry",
                redisTemplate.opsForValue()
                        .get(IDEMPOTENCY_KEY)
        );
    }

    private Map<String, String> drawMessage(
            String messageId) {

        return Map.of(
                "messageId",
                messageId,
                "messageData",
                """
                {
                  "activityId": 1001,
                  "prizeId": 2001,
                  "winnerList": []
                }
                """
        );
    }
}
