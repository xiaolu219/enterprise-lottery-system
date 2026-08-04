package com.example.lotterysystem;

import com.example.lotterysystem.dao.dataobject.ActivityPrizeDO;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.service.activitystatus.operater.PrizeOperator;
import com.example.lotterysystem.service.dto.ConvertActivityStatusDTO;
import com.example.lotterysystem.service.enums.ActivityPrizeStatusEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PrizeOperatorUnitTest {

    private PrizeOperator operator;
    private ActivityPrizeMapper activityPrizeMapper;

    @BeforeEach
    void setUp() {
        operator = new PrizeOperator();
        activityPrizeMapper = mock(ActivityPrizeMapper.class);

        ReflectionTestUtils.setField(
                operator,
                "activityPrizeMapper",
                activityPrizeMapper
        );
    }

    @Test
    void shouldConvertWhenPrizeStatusIsDifferent() {
        ConvertActivityStatusDTO dto = createDto();
        ActivityPrizeDO prize = mock(ActivityPrizeDO.class);

        when(prize.getStatus()).thenReturn("INIT");

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(prize);

        assertTrue(operator.needConvert(dto));
    }

    @Test
    void shouldSkipWhenPrizeAlreadyHasTargetStatus() {
        ConvertActivityStatusDTO dto = createDto();
        ActivityPrizeDO prize = mock(ActivityPrizeDO.class);

        when(prize.getStatus()).thenReturn("COMPLETED");

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(prize);

        assertFalse(operator.needConvert(dto));
    }

    @Test
    void shouldSkipWhenPrizeDoesNotExist() {
        ConvertActivityStatusDTO dto = createDto();

        when(activityPrizeMapper.selectByAPId(
                1001L,
                2001L
        )).thenReturn(null);

        assertFalse(operator.needConvert(dto));
    }

    @Test
    void shouldUpdatePrizeStatus() {
        ConvertActivityStatusDTO dto = createDto();

        boolean result = operator.convert(dto);

        assertTrue(result);

        verify(activityPrizeMapper).updateStatus(
                1001L,
                2001L,
                "COMPLETED"
        );
    }

    @Test
    void shouldReturnFalseWhenDatabaseUpdateFails() {
        ConvertActivityStatusDTO dto = createDto();

        doThrow(new RuntimeException("database unavailable"))
                .when(activityPrizeMapper)
                .updateStatus(
                        1001L,
                        2001L,
                        "COMPLETED"
                );

        boolean result = operator.convert(dto);

        assertFalse(result);
    }

    private ConvertActivityStatusDTO createDto() {
        ConvertActivityStatusDTO dto =
                new ConvertActivityStatusDTO();

        dto.setActivityId(1001L);
        dto.setPrizeId(2001L);
        dto.setTargetPrizeStatus(
                ActivityPrizeStatusEnum.COMPLETED
        );

        return dto;
    }
}
