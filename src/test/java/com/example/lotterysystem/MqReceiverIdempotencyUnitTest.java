package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.dao.mapper.WinningRecordMapper;
import com.example.lotterysystem.service.DrawPrizeService;
import com.example.lotterysystem.service.activitystatus.ActivityStatusManager;
import com.example.lotterysystem.service.mq.MqReceiver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class MqReceiverIdempotencyUnitTest {

    private static final String IDEMPOTENCY_KEY =
            "LOTTERY_DRAW_1001_2001";

    private MqReceiver receiver;

    private DrawPrizeService drawPrizeService;
    private ActivityStatusManager activityStatusManager;
    private ThreadPoolTaskExecutor taskExecutor;
    private ActivityPrizeMapper activityPrizeMapper;
    private WinningRecordMapper winningRecordMapper;
    private RedisUtil redisUtil;

    @BeforeEach
    void setUp() {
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

        redisUtil =
                mock(RedisUtil.class);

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

        when(redisUtil.setIfAbsent(
                anyString(),
                anyString(),
                anyLong()
        )).thenReturn(true, false);

        when(drawPrizeService
                .checkDrawPrizeParam(any()))
                .thenReturn(true);

        when(drawPrizeService
                .saveWinnerRecords(any()))
                .thenReturn(List.of());
    }

    @Test
    void shouldProcessRedeliveredMessageOnlyOnce()
            throws Exception {

        Map<String, String> message =
                drawMessage("message-1001");

        receiver.process(message);
        receiver.process(message);

        verify(redisUtil, times(2))
                .setIfAbsent(
                        eq(IDEMPOTENCY_KEY),
                        eq("message-1001"),
                        anyLong()
                );

        verify(drawPrizeService, times(1))
                .checkDrawPrizeParam(any());

        verify(activityStatusManager, times(1))
                .handlerEvent(any());

        verify(drawPrizeService, times(1))
                .saveWinnerRecords(any());

        verify(taskExecutor, times(1))
                .execute(any(Runnable.class));
    }

    @Test
    void shouldProcessSameActivityPrizeOnlyOnce()
            throws Exception {

        receiver.process(
                drawMessage("message-1001")
        );

        receiver.process(
                drawMessage("message-1002")
        );

        verify(drawPrizeService, times(1))
                .checkDrawPrizeParam(any());

        verify(activityStatusManager, times(1))
                .handlerEvent(any());

        verify(drawPrizeService, times(1))
                .saveWinnerRecords(any());

        verify(taskExecutor, times(1))
                .execute(any(Runnable.class));
    }

    @Test
    void shouldReleaseIdempotencyKeyWhenProcessingFails() {
        RuntimeException originalFailure =
                new RuntimeException(
                        "simulated processing failure"
                );

        doThrow(originalFailure)
                .when(activityStatusManager)
                .handlerEvent(any());

        RuntimeException thrown = assertThrows(
                RuntimeException.class,
                () -> receiver.process(
                        drawMessage("message-1001")
                )
        );

        assertSame(originalFailure, thrown);

        verify(redisUtil)
                .del(IDEMPOTENCY_KEY);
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
