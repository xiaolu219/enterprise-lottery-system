package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.JacksonUtil;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.controller.param.DrawPrizeParam;
import com.example.lotterysystem.controller.param.ShowWinningRecordsParam;
import com.example.lotterysystem.dao.dataobject.ActivityDO;
import com.example.lotterysystem.dao.dataobject.ActivityPrizeDO;
import com.example.lotterysystem.dao.dataobject.PrizeDO;
import com.example.lotterysystem.dao.dataobject.UserDO;
import com.example.lotterysystem.dao.dataobject.WinningRecordDO;
import com.example.lotterysystem.dao.mapper.ActivityMapper;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.dao.mapper.PrizeMapper;
import com.example.lotterysystem.dao.mapper.UserMapper;
import com.example.lotterysystem.dao.mapper.WinningRecordMapper;
import com.example.lotterysystem.service.dto.WinningRecordDTO;
import com.example.lotterysystem.service.enums.ActivityPrizeStatusEnum;
import com.example.lotterysystem.service.enums.ActivityPrizeTiersEnum;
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

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DrawPrizeServiceImplDataFlowUnitTest {

    private static final long ACTIVITY_ID = 1001L;
    private static final long PRIZE_ID = 2001L;
    private static final long FIRST_USER_ID = 3001L;
    private static final long SECOND_USER_ID = 3002L;

    private static final String PRIZE_CACHE_KEY =
            "WINNING_RECORDS_1001_2001";

    private static final String ACTIVITY_CACHE_KEY =
            "WINNING_RECORDS_1001";

    private static final long CACHE_TIMEOUT =
            60L * 60 * 24 * 2;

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
    void saveWinnerRecordsShouldBuildInsertAndCachePrizeRecords() {
        DrawPrizeParam param = createDrawPrizeParam();

        ActivityDO activity =
                createActivity(ActivityStatusEnum.RUNNING);

        ActivityPrizeDO activityPrize =
                createActivityPrize();

        PrizeDO prize = createPrize();

        List<UserDO> users = createUsers();

        when(activityMapper.selectById(ACTIVITY_ID))
                .thenReturn(activity);

        when(userMapper.batchSelectByIds(
                List.of(
                        FIRST_USER_ID,
                        SECOND_USER_ID
                )
        )).thenReturn(users);

        when(prizeMapper.selectById(PRIZE_ID))
                .thenReturn(prize);

        when(activityPrizeMapper.selectByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(activityPrize);

        List<WinningRecordDO> result =
                drawPrizeService.saveWinnerRecords(param);

        ArgumentCaptor<List> insertCaptor =
                ArgumentCaptor.forClass(List.class);

        verify(winningRecordMapper)
                .batchInsert(insertCaptor.capture());

        List<WinningRecordDO> insertedRecords =
                insertCaptor.getValue();

        assertEquals(2, result.size());
        assertEquals(2, insertedRecords.size());

        WinningRecordDO first =
                insertedRecords.get(0);

        assertEquals(ACTIVITY_ID, first.getActivityId());
        assertEquals(
                "unit-test-activity",
                first.getActivityName()
        );
        assertEquals(PRIZE_ID, first.getPrizeId());
        assertEquals(
                "unit-test-prize",
                first.getPrizeName()
        );
        assertEquals(
                ActivityPrizeTiersEnum.FIRST_PRIZE.name(),
                first.getPrizeTier()
        );
        assertEquals(
                FIRST_USER_ID,
                first.getWinnerId()
        );
        assertEquals(
                "winner-one",
                first.getWinnerName()
        );
        assertEquals(
                "winner-one@example.com",
                first.getWinnerEmail()
        );
        assertEquals(
                param.getWinningTime(),
                first.getWinningTime()
        );

        verify(redisUtil).set(
                eq(PRIZE_CACHE_KEY),
                anyString(),
                eq(CACHE_TIMEOUT)
        );

        verify(
                winningRecordMapper,
                never()
        ).selectByActivityId(anyLong());

        verify(
                redisUtil,
                times(1)
        ).set(
                anyString(),
                anyString(),
                anyLong()
        );
    }

    @Test
    void saveWinnerRecordsShouldAlsoCacheActivityWhenCompleted() {
        DrawPrizeParam param = createDrawPrizeParam();

        ActivityDO activity =
                createActivity(ActivityStatusEnum.COMPLETED);

        List<WinningRecordDO> allActivityRecords =
                List.of(createWinningRecord());

        when(activityMapper.selectById(ACTIVITY_ID))
                .thenReturn(activity);

        when(userMapper.batchSelectByIds(
                List.of(
                        FIRST_USER_ID,
                        SECOND_USER_ID
                )
        )).thenReturn(createUsers());

        when(prizeMapper.selectById(PRIZE_ID))
                .thenReturn(createPrize());

        when(activityPrizeMapper.selectByAPId(
                ACTIVITY_ID,
                PRIZE_ID
        )).thenReturn(createActivityPrize());

        when(winningRecordMapper.selectByActivityId(
                ACTIVITY_ID
        )).thenReturn(allActivityRecords);

        List<WinningRecordDO> result =
                drawPrizeService.saveWinnerRecords(param);

        assertEquals(2, result.size());

        verify(winningRecordMapper)
                .selectByActivityId(ACTIVITY_ID);

        verify(redisUtil).set(
                eq(PRIZE_CACHE_KEY),
                anyString(),
                eq(CACHE_TIMEOUT)
        );

        verify(redisUtil).set(
                eq(ACTIVITY_CACHE_KEY),
                anyString(),
                eq(CACHE_TIMEOUT)
        );

        verify(
                redisUtil,
                times(2)
        ).set(
                anyString(),
                anyString(),
                anyLong()
        );
    }

    @Test
    void getRecordsShouldReturnCacheDataWithoutQueryingDatabase() {
        ShowWinningRecordsParam param =
                createShowParam(PRIZE_ID);

        WinningRecordDO record =
                createWinningRecord();

        when(redisUtil.get(PRIZE_CACHE_KEY))
                .thenReturn(
                        JacksonUtil.writeValueAsString(
                                List.of(record)
                        )
                );

        List<WinningRecordDTO> result =
                drawPrizeService.getRecords(param);

        assertEquals(1, result.size());

        WinningRecordDTO dto = result.get(0);

        assertEquals(
                record.getWinnerId(),
                dto.getWinnerId()
        );
        assertEquals(
                record.getWinnerName(),
                dto.getWinnerName()
        );
        assertEquals(
                record.getPrizeName(),
                dto.getPrizeName()
        );
        assertEquals(
                ActivityPrizeTiersEnum.FIRST_PRIZE,
                dto.getPrizeTier()
        );
        assertEquals(
                record.getWinningTime(),
                dto.getWinningTime()
        );

        verifyNoInteractions(winningRecordMapper);

        verify(
                redisUtil,
                never()
        ).set(
                anyString(),
                anyString(),
                anyLong()
        );
    }

    @Test
    void getRecordsShouldQueryAndPopulateCacheWhenCacheMisses() {
        ShowWinningRecordsParam param =
                createShowParam(PRIZE_ID);

        WinningRecordDO record =
                createWinningRecord();

        when(redisUtil.get(PRIZE_CACHE_KEY))
                .thenReturn(null);

        when(
                winningRecordMapper
                        .selectByActivityIdOrPrizeId(
                                ACTIVITY_ID,
                                PRIZE_ID
                        )
        ).thenReturn(List.of(record));

        List<WinningRecordDTO> result =
                drawPrizeService.getRecords(param);

        assertEquals(1, result.size());

        verify(
                winningRecordMapper
        ).selectByActivityIdOrPrizeId(
                ACTIVITY_ID,
                PRIZE_ID
        );

        verify(redisUtil).set(
                eq(PRIZE_CACHE_KEY),
                anyString(),
                eq(CACHE_TIMEOUT)
        );
    }

    @Test
    void getRecordsShouldReturnEmptyAndNotCacheWhenDatabaseIsEmpty() {
        ShowWinningRecordsParam param =
                createShowParam(null);

        when(redisUtil.get(ACTIVITY_CACHE_KEY))
                .thenReturn("");

        when(
                winningRecordMapper
                        .selectByActivityIdOrPrizeId(
                                ACTIVITY_ID,
                                null
                        )
        ).thenReturn(List.of());

        List<WinningRecordDTO> result =
                drawPrizeService.getRecords(param);

        assertNotNull(result);
        assertTrue(result.isEmpty());

        verify(
                redisUtil,
                never()
        ).set(
                anyString(),
                anyString(),
                anyLong()
        );
    }

    @Test
    void deleteRecordsShouldDoNothingWhenActivityIdIsNull() {
        drawPrizeService.deleteRecords(
                null,
                PRIZE_ID
        );

        verifyNoInteractions(
                winningRecordMapper,
                redisUtil
        );
    }

    @Test
    void deleteRecordsShouldDeleteDatabaseAndBothCacheLevels() {
        when(redisUtil.hasKey(PRIZE_CACHE_KEY))
                .thenReturn(true);

        when(redisUtil.hasKey(ACTIVITY_CACHE_KEY))
                .thenReturn(true);

        drawPrizeService.deleteRecords(
                ACTIVITY_ID,
                PRIZE_ID
        );

        verify(winningRecordMapper)
                .deleteRecords(
                        ACTIVITY_ID,
                        PRIZE_ID
                );

        verify(redisUtil).del(PRIZE_CACHE_KEY);
        verify(redisUtil).del(ACTIVITY_CACHE_KEY);

        verify(
                redisUtil,
                times(2)
        ).hasKey(anyString());

        verify(
                redisUtil,
                times(2)
        ).del(anyString());
    }

    @Test
    void deleteRecordsShouldDeleteOnlyActivityCacheWithoutPrizeId() {
        when(redisUtil.hasKey(ACTIVITY_CACHE_KEY))
                .thenReturn(true);

        drawPrizeService.deleteRecords(
                ACTIVITY_ID,
                null
        );

        verify(winningRecordMapper)
                .deleteRecords(
                        ACTIVITY_ID,
                        null
                );

        verify(redisUtil)
                .hasKey(ACTIVITY_CACHE_KEY);

        verify(redisUtil)
                .del(ACTIVITY_CACHE_KEY);

        verify(
                redisUtil,
                times(1)
        ).hasKey(anyString());

        verify(
                redisUtil,
                times(1)
        ).del(anyString());
    }

    private DrawPrizeParam createDrawPrizeParam() {
        DrawPrizeParam param =
                new DrawPrizeParam();

        param.setActivityId(ACTIVITY_ID);
        param.setPrizeId(PRIZE_ID);
        param.setWinningTime(
                new Date(1754352000000L)
        );

        DrawPrizeParam.Winner first =
                new DrawPrizeParam.Winner();

        first.setUserId(FIRST_USER_ID);
        first.setUserName("winner-one");

        DrawPrizeParam.Winner second =
                new DrawPrizeParam.Winner();

        second.setUserId(SECOND_USER_ID);
        second.setUserName("winner-two");

        param.setWinnerList(
                List.of(first, second)
        );

        return param;
    }

    private ShowWinningRecordsParam createShowParam(
            Long prizeId) {

        ShowWinningRecordsParam param =
                new ShowWinningRecordsParam();

        param.setActivityId(ACTIVITY_ID);
        param.setPrizeId(prizeId);

        return param;
    }

    private ActivityDO createActivity(
            ActivityStatusEnum status) {

        ActivityDO activity =
                new ActivityDO();

        activity.setId(ACTIVITY_ID);
        activity.setActivityName(
                "unit-test-activity"
        );
        activity.setStatus(status.name());

        return activity;
    }

    private ActivityPrizeDO createActivityPrize() {
        ActivityPrizeDO activityPrize =
                new ActivityPrizeDO();

        activityPrize.setActivityId(ACTIVITY_ID);
        activityPrize.setPrizeId(PRIZE_ID);
        activityPrize.setPrizeAmount(2L);
        activityPrize.setPrizeTiers(
                ActivityPrizeTiersEnum
                        .FIRST_PRIZE
                        .name()
        );
        activityPrize.setStatus(
                ActivityPrizeStatusEnum
                        .INIT
                        .name()
        );

        return activityPrize;
    }

    private PrizeDO createPrize() {
        PrizeDO prize = new PrizeDO();

        prize.setId(PRIZE_ID);
        prize.setName("unit-test-prize");

        return prize;
    }

    private List<UserDO> createUsers() {
        UserDO first = new UserDO();

        first.setId(FIRST_USER_ID);
        first.setUserName("winner-one");
        first.setEmail(
                "winner-one@example.com"
        );

        UserDO second = new UserDO();

        second.setId(SECOND_USER_ID);
        second.setUserName("winner-two");
        second.setEmail(
                "winner-two@example.com"
        );

        return List.of(first, second);
    }

    private WinningRecordDO createWinningRecord() {
        WinningRecordDO record =
                new WinningRecordDO();

        record.setActivityId(ACTIVITY_ID);
        record.setActivityName(
                "unit-test-activity"
        );
        record.setPrizeId(PRIZE_ID);
        record.setPrizeName(
                "unit-test-prize"
        );
        record.setPrizeTier(
                ActivityPrizeTiersEnum
                        .FIRST_PRIZE
                        .name()
        );
        record.setWinnerId(FIRST_USER_ID);
        record.setWinnerName("winner-one");
        record.setWinnerEmail(
                "winner-one@example.com"
        );
        record.setWinningTime(
                new Date(1754352000000L)
        );

        return record;
    }
}