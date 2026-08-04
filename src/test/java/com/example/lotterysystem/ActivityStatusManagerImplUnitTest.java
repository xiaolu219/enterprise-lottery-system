package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.service.ActivityService;
import com.example.lotterysystem.service.activitystatus.impl.ActivityStatusManagerImpl;
import com.example.lotterysystem.service.activitystatus.operater.AbstractActivityOperator;
import com.example.lotterysystem.service.dto.ConvertActivityStatusDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class ActivityStatusManagerImplUnitTest {

    private ActivityStatusManagerImpl manager;
    private ActivityService activityService;
    private Map<String, AbstractActivityOperator> operatorMap;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        manager = new ActivityStatusManagerImpl();
        activityService = mock(ActivityService.class);

        ReflectionTestUtils.setField(
                manager,
                "activityService",
                activityService
        );

        operatorMap =
                (Map<String, AbstractActivityOperator>)
                        ReflectionTestUtils.getField(
                                manager,
                                "operatorMap"
                        );

        operatorMap.clear();
    }

    @Test
    void shouldExecuteSequenceOneBeforeSequenceTwo() {
        ConvertActivityStatusDTO dto = createDto();

        AbstractActivityOperator sequenceOne =
                mock(AbstractActivityOperator.class);
        AbstractActivityOperator sequenceTwo =
                mock(AbstractActivityOperator.class);

        when(sequenceOne.sequence()).thenReturn(1);
        when(sequenceOne.needConvert(dto)).thenReturn(true);
        when(sequenceOne.convert(dto)).thenReturn(true);

        when(sequenceTwo.sequence()).thenReturn(2);
        when(sequenceTwo.needConvert(dto)).thenReturn(true);
        when(sequenceTwo.convert(dto)).thenReturn(true);

        operatorMap.put("sequenceOne", sequenceOne);
        operatorMap.put("sequenceTwo", sequenceTwo);

        manager.handlerEvent(dto);

        InOrder inOrder = inOrder(
                sequenceOne,
                sequenceTwo,
                activityService
        );

        inOrder.verify(sequenceOne).convert(dto);
        inOrder.verify(sequenceTwo).convert(dto);
        inOrder.verify(activityService).cacheActivity(1001L);
    }

    @Test
    void shouldNotRefreshCacheWhenNoStatusChanges() {
        ConvertActivityStatusDTO dto = createDto();

        AbstractActivityOperator operator =
                mock(AbstractActivityOperator.class);

        when(operator.sequence()).thenReturn(1);
        when(operator.needConvert(dto)).thenReturn(false);

        operatorMap.put("operator", operator);

        manager.handlerEvent(dto);

        verify(operator, never()).convert(dto);
        verify(activityService, never()).cacheActivity(anyLong());
    }

    @Test
    void shouldStopAndThrowWhenConversionFails() {
        ConvertActivityStatusDTO dto = createDto();

        AbstractActivityOperator failedOperator =
                mock(AbstractActivityOperator.class);
        AbstractActivityOperator laterOperator =
                mock(AbstractActivityOperator.class);

        when(failedOperator.sequence()).thenReturn(1);
        when(failedOperator.needConvert(dto)).thenReturn(true);
        when(failedOperator.convert(dto)).thenReturn(false);

        when(laterOperator.sequence()).thenReturn(2);
        when(laterOperator.needConvert(dto)).thenReturn(true);
        when(laterOperator.convert(dto)).thenReturn(true);

        operatorMap.put("failedOperator", failedOperator);
        operatorMap.put("laterOperator", laterOperator);

        assertThrows(
                ServiceException.class,
                () -> manager.handlerEvent(dto)
        );

        verify(laterOperator, never()).convert(dto);
        verify(activityService, never()).cacheActivity(anyLong());
    }

    private ConvertActivityStatusDTO createDto() {
        ConvertActivityStatusDTO dto =
                new ConvertActivityStatusDTO();
        dto.setActivityId(1001L);
        return dto;
    }
}
