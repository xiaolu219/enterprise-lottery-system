package com.example.lotterysystem;

import com.example.lotterysystem.common.errorcode.ServiceErrorCodeConstants;
import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.controller.param.DrawPrizeParam;
import com.example.lotterysystem.dao.dataobject.ActivityPrizeDO;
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
import static org.mockito.Mockito.*;

class MqReceiverUnitTest {

    private static final long ACTIVITY_ID = 1001L;
    private static final long PRIZE_ID = 2001L;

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

        redisUtil = mock(RedisUtil.class);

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
        )).thenReturn(true);
    }

    @Test
    void shouldIgnoreInvalidDrawRequest()
            throws Exception {

        when(drawPrizeService.checkDrawPrizeParam(
                any(DrawPrizeParam.class)
        )).thenReturn(false);

        receiver.process(validMessage());

        verify(activityStatusManager, never())
                .handlerEvent(any());

        verify(drawPrizeService, never())
                .saveWinnerRecords(any());

        verifyNoInteractions(taskExecutor);
    }

    @Test
    void shouldProcessValidRequestAndScheduleNotifications()
            throws Exception {

        when(drawPrizeService.checkDrawPrizeParam(
                any(DrawPrizeParam.class)
        )).thenReturn(true);

        when(drawPrizeService.saveWinnerRecords(
                any(DrawPrizeParam.class)
        )).thenReturn(List.of());

        receiver.process(validMessage());

        verify(activityStatusManager)
                .handlerEvent(any());

        verify(drawPrizeService)
                .saveWinnerRecords(
                        argThat(param ->
                                ACTIVITY_ID ==
                                        param.getActivityId()
                                        && PRIZE_ID ==
                                        param.getPrizeId()
                        )
                );

        verify(taskExecutor, times(2))
                .execute(any(Runnable.class));
    }

    @Test
    void shouldRollbackStatusAndWinnerWhenProcessingFails() {
        ServiceException originalException =
                new ServiceException(
                        ServiceErrorCodeConstants
                                .ACTIVITY_STATUS_CONVERT_ERROR
                );

        when(drawPrizeService.checkDrawPrizeParam(
                any(DrawPrizeParam.class)
        )).thenReturn(true);

        doThrow(originalException)
                .when(activityStatusManager)
                .handlerEvent(any());

        ActivityPrizeDO prize =
                mock(ActivityPrizeDO.class);

        when(prize.getStatus())
                .thenReturn("COMPLETED");

        when(activityPrizeMapper.selectByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(prize);

        when(winningRecordMapper.countByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(1);

        ServiceException thrown = assertThrows(
                ServiceException.class,
                () -> receiver.process(validMessage())
        );

        assertSame(originalException, thrown);

        verify(activityStatusManager)
                .rollbackHandlerEvent(any());

        verify(drawPrizeService)
                .deleteRecords(
                        ACTIVITY_ID,
                        PRIZE_ID
                );
    }

    @Test
    void shouldRollbackWinnerEvenWhenStatusNeedsNoRollback() {
        ServiceException originalException =
                new ServiceException(
                        ServiceErrorCodeConstants
                                .ACTIVITY_STATUS_CONVERT_ERROR
                );

        when(drawPrizeService.checkDrawPrizeParam(
                any(DrawPrizeParam.class)
        )).thenReturn(true);

        doThrow(originalException)
                .when(activityStatusManager)
                .handlerEvent(any());

        ActivityPrizeDO prize =
                mock(ActivityPrizeDO.class);

        when(prize.getStatus())
                .thenReturn("INIT");

        when(activityPrizeMapper.selectByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(prize);

        when(winningRecordMapper.countByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(1);

        assertThrows(
                ServiceException.class,
                () -> receiver.process(validMessage())
        );

        verify(activityStatusManager, never())
                .rollbackHandlerEvent(any());

        verify(drawPrizeService)
                .deleteRecords(
                        ACTIVITY_ID,
                        PRIZE_ID
                );
    }

    @Test
    void shouldPreserveOriginalFailureWhenPrizeRelationMissing() {
        ServiceException originalException =
                new ServiceException(
                        ServiceErrorCodeConstants
                                .ACTIVITY_STATUS_CONVERT_ERROR
                );

        when(drawPrizeService.checkDrawPrizeParam(
                any(DrawPrizeParam.class)
        )).thenReturn(true);

        doThrow(originalException)
                .when(activityStatusManager)
                .handlerEvent(any());

        when(activityPrizeMapper.selectByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(null);

        when(winningRecordMapper.countByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(0);

        ServiceException thrown = assertThrows(
                ServiceException.class,
                () -> receiver.process(validMessage())
        );

        assertSame(originalException, thrown);
    }

    private Map<String, String> validMessage() {
        return Map.of(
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
