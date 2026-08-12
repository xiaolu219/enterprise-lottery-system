package com.example.lotterysystem;

import com.example.lotterysystem.dao.dataobject.ActivityUserDO;
import com.example.lotterysystem.dao.mapper.ActivityUserMapper;
import com.example.lotterysystem.service.activitystatus.operater.UserOperator;
import com.example.lotterysystem.service.dto.ConvertActivityStatusDTO;
import com.example.lotterysystem.service.enums.ActivityUserStatusEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UserOperatorUnitTest {

    private UserOperator operator;
    private ActivityUserMapper activityUserMapper;

    @BeforeEach
    void setUp() {
        operator = new UserOperator();
        activityUserMapper = mock(ActivityUserMapper.class);

        ReflectionTestUtils.setField(
                operator,
                "activityUserMapper",
                activityUserMapper
        );
    }

    @Test
    void shouldConvertWhenAtLeastOneUserHasDifferentStatus() {
        ConvertActivityStatusDTO dto = createDto();

        ActivityUserDO completedUser = mock(ActivityUserDO.class);
        ActivityUserDO initUser = mock(ActivityUserDO.class);

        when(completedUser.getStatus()).thenReturn("COMPLETED");
        when(initUser.getStatus()).thenReturn("INIT");

        when(activityUserMapper.batchSelectByAUIds(
                1001L,
                List.of(11L, 12L)
        )).thenReturn(List.of(completedUser, initUser));

        assertTrue(operator.needConvert(dto));
    }

    @Test
    void shouldSkipWhenAllUsersAlreadyHaveTargetStatus() {
        ConvertActivityStatusDTO dto = createDto();

        ActivityUserDO firstUser = mock(ActivityUserDO.class);
        ActivityUserDO secondUser = mock(ActivityUserDO.class);

        when(firstUser.getStatus()).thenReturn("COMPLETED");
        when(secondUser.getStatus()).thenReturn("COMPLETED");

        when(activityUserMapper.batchSelectByAUIds(
                1001L,
                List.of(11L, 12L)
        )).thenReturn(List.of(firstUser, secondUser));

        assertFalse(operator.needConvert(dto));
    }

    @Test
    void shouldBatchUpdateUserStatus() {
        ConvertActivityStatusDTO dto = createDto();

        boolean result = operator.convert(dto);

        assertTrue(result);

        verify(activityUserMapper).batchUpdateStatus(
                1001L,
                List.of(11L, 12L),
                "COMPLETED"
        );
    }

    private ConvertActivityStatusDTO createDto() {
        ConvertActivityStatusDTO dto =
                new ConvertActivityStatusDTO();

        dto.setActivityId(1001L);
        dto.setUserIds(List.of(11L, 12L));
        dto.setTargetUserStatus(
                ActivityUserStatusEnum.COMPLETED
        );

        return dto;
    }
}
