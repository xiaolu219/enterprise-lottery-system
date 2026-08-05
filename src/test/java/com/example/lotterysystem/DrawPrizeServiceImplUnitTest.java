package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.JacksonUtil;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.controller.param.DrawPrizeParam;
import com.example.lotterysystem.dao.dataobject.ActivityDO;
import com.example.lotterysystem.dao.dataobject.ActivityPrizeDO;
import com.example.lotterysystem.dao.mapper.ActivityMapper;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.dao.mapper.PrizeMapper;
import com.example.lotterysystem.dao.mapper.UserMapper;
import com.example.lotterysystem.dao.mapper.WinningRecordMapper;
import com.example.lotterysystem.service.enums.ActivityPrizeStatusEnum;
import com.example.lotterysystem.service.enums.ActivityStatusEnum;
import com.example.lotterysystem.service.impl.DrawPrizeServiceImpl;
import com.example.lotterysystem.service.mq.ReliableRabbitPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.List;
import java.util.Map;

import static com.example.lotterysystem.common.config.DirectRabbitConfig.EXCHANGE_NAME;
import static com.example.lotterysystem.common.config.DirectRabbitConfig.ROUTING;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DrawPrizeServiceImplUnitTest {

    @Mock
    private ReliableRabbitPublisher reliableRabbitPublisher;

    @Mock
    private ActivityMapper activityMapper;

    @Mock
    private ActivityPrizeMapper activityPrizeMapper;

    @Mock
    private UserMapper userMapper;

    @Mock
    private PrizeMapper prizeMapper;

    @Mock
    private WinningRecordMapper winningRecordMapper;

    @Mock
    private RedisUtil redisUtil;

    @InjectMocks
    private DrawPrizeServiceImpl drawPrizeService;

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void drawPrizeShouldPublishMessageWithMatchingMessageId() {
        DrawPrizeParam param = createValidParam();

        drawPrizeService.drawPrize(param);

        ArgumentCaptor<Map> messageCaptor =
                ArgumentCaptor.forClass(Map.class);

        ArgumentCaptor<String> messageIdCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(reliableRabbitPublisher).publish(
                eq(EXCHANGE_NAME),
                eq(ROUTING),
                messageCaptor.capture(),
                messageIdCaptor.capture()
        );

        String messageId = messageIdCaptor.getValue();
        Map<String, String> message = messageCaptor.getValue();

        assertNotNull(messageId);
        assertFalse(messageId.isBlank());
        assertEquals(
                messageId,
                message.get("messageId")
        );
        assertEquals(
                JacksonUtil.writeValueAsString(param),
                message.get("messageData")
        );
    }

    @Test
    void checkDrawPrizeParamShouldReturnFalseWhenActivityIsMissing() {
        DrawPrizeParam param = createValidParam();

        when(activityMapper.selectById(1001L))
                .thenReturn(null);

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(createValidActivityPrize());

        Boolean result =
                drawPrizeService.checkDrawPrizeParam(param);

        assertFalse(result);
    }

    @Test
    void checkDrawPrizeParamShouldReturnFalseWhenActivityCompleted() {
        DrawPrizeParam param = createValidParam();

        ActivityDO activity = createRunningActivity();
        activity.setStatus(
                ActivityStatusEnum.COMPLETED.name()
        );

        when(activityMapper.selectById(1001L))
                .thenReturn(activity);

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(createValidActivityPrize());

        Boolean result =
                drawPrizeService.checkDrawPrizeParam(param);

        assertFalse(result);
    }

    @Test
    void checkDrawPrizeParamShouldReturnFalseWhenPrizeCompleted() {
        DrawPrizeParam param = createValidParam();

        ActivityPrizeDO activityPrize =
                createValidActivityPrize();

        activityPrize.setStatus(
                ActivityPrizeStatusEnum.COMPLETED.name()
        );

        when(activityMapper.selectById(1001L))
                .thenReturn(createRunningActivity());

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(activityPrize);

        Boolean result =
                drawPrizeService.checkDrawPrizeParam(param);

        assertFalse(result);
    }

    @Test
    void checkDrawPrizeParamShouldReturnFalseWhenWinnerCountMismatch() {
        DrawPrizeParam param = createValidParam();

        ActivityPrizeDO activityPrize =
                createValidActivityPrize();

        activityPrize.setPrizeAmount(1L);

        when(activityMapper.selectById(1001L))
                .thenReturn(createRunningActivity());

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(activityPrize);

        Boolean result =
                drawPrizeService.checkDrawPrizeParam(param);

        assertFalse(result);
    }

    @Test
    void checkDrawPrizeParamShouldReturnTrueWhenRequestIsValid() {
        DrawPrizeParam param = createValidParam();

        when(activityMapper.selectById(1001L))
                .thenReturn(createRunningActivity());

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(createValidActivityPrize());

        Boolean result =
                drawPrizeService.checkDrawPrizeParam(param);

        assertTrue(result);
    }

    private DrawPrizeParam createValidParam() {
        DrawPrizeParam param =
                new DrawPrizeParam();

        param.setActivityId(1001L);
        param.setPrizeId(2001L);
        param.setWinningTime(new Date(1754352000000L));

        DrawPrizeParam.Winner firstWinner =
                new DrawPrizeParam.Winner();

        firstWinner.setUserId(3001L);
        firstWinner.setUserName("winner-one");

        DrawPrizeParam.Winner secondWinner =
                new DrawPrizeParam.Winner();

        secondWinner.setUserId(3002L);
        secondWinner.setUserName("winner-two");

        param.setWinnerList(
                List.of(
                        firstWinner,
                        secondWinner
                )
        );

        return param;
    }

    private ActivityDO createRunningActivity() {
        ActivityDO activity =
                new ActivityDO();

        activity.setId(1001L);
        activity.setActivityName("unit-test-activity");
        activity.setStatus(
                ActivityStatusEnum.RUNNING.name()
        );

        return activity;
    }

    private ActivityPrizeDO createValidActivityPrize() {
        ActivityPrizeDO activityPrize =
                new ActivityPrizeDO();

        activityPrize.setActivityId(1001L);
        activityPrize.setPrizeId(2001L);
        activityPrize.setPrizeAmount(2L);
        activityPrize.setStatus(
                ActivityPrizeStatusEnum.INIT.name()
        );

        return activityPrize;
    }
}