package com.example.lotterysystem;

import com.example.lotterysystem.dao.dataobject.ActivityDO;
import com.example.lotterysystem.dao.mapper.ActivityMapper;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.service.activitystatus.operater.ActivityOperator;
import com.example.lotterysystem.service.dto.ConvertActivityStatusDTO;
import com.example.lotterysystem.service.enums.ActivityPrizeStatusEnum;
import com.example.lotterysystem.service.enums.ActivityStatusEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActivityOperatorUnitTest {

    private ActivityOperator operator;
    private ActivityMapper activityMapper;
    private ActivityPrizeMapper activityPrizeMapper;

    @BeforeEach
    void setUp() {
        operator = new ActivityOperator();
        activityMapper = mock(ActivityMapper.class);
        activityPrizeMapper = mock(ActivityPrizeMapper.class);

        ReflectionTestUtils.setField(
                operator,
                "activityMapper",
                activityMapper
        );

        ReflectionTestUtils.setField(
                operator,
                "activityPrizeMapper",
                activityPrizeMapper
        );
    }

    @Test
    void shouldUseSecondExecutionSequence() {
        assertEquals(2, operator.sequence());
    }

    @Test
    void shouldConvertWhenAllPrizesAreCompleted() {
        ConvertActivityStatusDTO dto = createDto();
        ActivityDO activity = mock(ActivityDO.class);

        when(activity.getStatus()).thenReturn("RUNNING");
        when(activityMapper.selectById(1001L))
                .thenReturn(activity);

        when(activityPrizeMapper.countPrize(
                1001L,
                ActivityPrizeStatusEnum.INIT.name()
        )).thenReturn(0);

        assertTrue(operator.needConvert(dto));
    }

    @Test
    void shouldNotConvertWhileInitialPrizeRemains() {
        ConvertActivityStatusDTO dto = createDto();
        ActivityDO activity = mock(ActivityDO.class);

        when(activity.getStatus()).thenReturn("RUNNING");
        when(activityMapper.selectById(1001L))
                .thenReturn(activity);

        when(activityPrizeMapper.countPrize(
                1001L,
                ActivityPrizeStatusEnum.INIT.name()
        )).thenReturn(1);

        assertFalse(operator.needConvert(dto));
    }

    @Test
    void shouldSkipWhenActivityAlreadyHasTargetStatus() {
        ConvertActivityStatusDTO dto = createDto();
        ActivityDO activity = mock(ActivityDO.class);

        when(activity.getStatus()).thenReturn("COMPLETED");
        when(activityMapper.selectById(1001L))
                .thenReturn(activity);

        assertFalse(operator.needConvert(dto));

        verify(activityPrizeMapper, never())
                .countPrize(anyLong(), anyString());
    }

    @Test
    void shouldSkipWhenActivityDoesNotExist() {
        ConvertActivityStatusDTO dto = createDto();

        when(activityMapper.selectById(1001L))
                .thenReturn(null);

        assertFalse(operator.needConvert(dto));

        verify(activityPrizeMapper, never())
                .countPrize(anyLong(), anyString());
    }

    @Test
    void shouldUpdateActivityStatus() {
        ConvertActivityStatusDTO dto = createDto();

        boolean result = operator.convert(dto);

        assertTrue(result);

        verify(activityMapper).updateStatus(
                1001L,
                "COMPLETED"
        );
    }

    @Test
    void shouldReturnFalseWhenActivityUpdateFails() {
        ConvertActivityStatusDTO dto = createDto();

        doThrow(new RuntimeException("database unavailable"))
                .when(activityMapper)
                .updateStatus(
                        1001L,
                        "COMPLETED"
                );

        boolean result = operator.convert(dto);

        assertFalse(result);
    }

    private ConvertActivityStatusDTO createDto() {
        ConvertActivityStatusDTO dto =
                new ConvertActivityStatusDTO();

        dto.setActivityId(1001L);
        dto.setTargetActivityStatus(
                ActivityStatusEnum.COMPLETED
        );

        return dto;
    }
}
