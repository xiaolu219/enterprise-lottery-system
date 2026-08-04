package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.service.ActivityService;
import com.example.lotterysystem.service.activitystatus.impl.ActivityStatusManagerImpl;
import com.example.lotterysystem.service.activitystatus.operater.AbstractActivityOperator;
import com.example.lotterysystem.service.dto.ConvertActivityStatusDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ActivityStatusRollbackUnitTest {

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
    void shouldRefreshCacheAfterSuccessfulRollback() {
        ConvertActivityStatusDTO dto = createDto();

        AbstractActivityOperator firstOperator =
                mock(AbstractActivityOperator.class);
        AbstractActivityOperator secondOperator =
                mock(AbstractActivityOperator.class);

        when(firstOperator.convert(dto)).thenReturn(true);
        when(secondOperator.convert(dto)).thenReturn(true);

        operatorMap.put("firstOperator", firstOperator);
        operatorMap.put("secondOperator", secondOperator);

        manager.rollbackHandlerEvent(dto);

        verify(firstOperator).convert(dto);
        verify(secondOperator).convert(dto);
        verify(activityService).cacheActivity(1001L);
    }

    @Test
    void shouldThrowAndNotRefreshCacheWhenRollbackFails() {
        ConvertActivityStatusDTO dto = createDto();

        AbstractActivityOperator failedOperator =
                mock(AbstractActivityOperator.class);

        when(failedOperator.convert(dto)).thenReturn(false);

        operatorMap.put("failedOperator", failedOperator);

        assertThrows(
                ServiceException.class,
                () -> manager.rollbackHandlerEvent(dto)
        );

        verify(activityService, never())
                .cacheActivity(anyLong());
    }

    @Test
    void rollbackMethodShouldBeTransactional() throws Exception {
        Method rollbackMethod =
                ActivityStatusManagerImpl.class.getMethod(
                        "rollbackHandlerEvent",
                        ConvertActivityStatusDTO.class
                );

        Transactional transactional =
                rollbackMethod.getAnnotation(Transactional.class);

        assertNotNull(
                transactional,
                "回滚方法必须开启事务"
        );

        assertArrayEquals(
                new Class<?>[]{Exception.class},
                transactional.rollbackFor()
        );
    }

    private ConvertActivityStatusDTO createDto() {
        ConvertActivityStatusDTO dto =
                new ConvertActivityStatusDTO();

        dto.setActivityId(1001L);

        return dto;
    }
}
