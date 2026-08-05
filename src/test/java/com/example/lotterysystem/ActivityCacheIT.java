package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.dao.dataobject.ActivityDO;
import com.example.lotterysystem.dao.mapper.ActivityMapper;
import com.example.lotterysystem.dao.mapper.ActivityPrizeMapper;
import com.example.lotterysystem.dao.mapper.ActivityUserMapper;
import com.example.lotterysystem.dao.mapper.PrizeMapper;
import com.example.lotterysystem.service.dto.ActivityDetailDTO;
import com.example.lotterysystem.service.impl.ActivityServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.data.redis.DataRedisTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@Testcontainers
@DataRedisTest
@org.springframework.context.annotation.Import(RedisUtil.class)
class ActivityCacheIT {

    private static final int REDIS_PORT = 6379;
    private static final long ACTIVITY_ID = 1001L;
    private static final String CACHE_KEY =
            "ACTIVITY_" + ACTIVITY_ID;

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
                "spring.data.redis.password",
                () -> ""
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

    private ActivityServiceImpl activityService;
    private ActivityMapper activityMapper;
    private ActivityPrizeMapper activityPrizeMapper;
    private ActivityUserMapper activityUserMapper;
    private PrizeMapper prizeMapper;

    @BeforeEach
    void setUp() {
        activityService = new ActivityServiceImpl();

        activityMapper = mock(ActivityMapper.class);
        activityPrizeMapper =
                mock(ActivityPrizeMapper.class);
        activityUserMapper =
                mock(ActivityUserMapper.class);
        prizeMapper = mock(PrizeMapper.class);

        ReflectionTestUtils.setField(
                activityService,
                "activityMapper",
                activityMapper
        );

        ReflectionTestUtils.setField(
                activityService,
                "activityPrizeMapper",
                activityPrizeMapper
        );

        ReflectionTestUtils.setField(
                activityService,
                "activityUserMapper",
                activityUserMapper
        );

        ReflectionTestUtils.setField(
                activityService,
                "prizeMapper",
                prizeMapper
        );

        ReflectionTestUtils.setField(
                activityService,
                "redisUtil",
                redisUtil
        );

        redisTemplate.delete(CACHE_KEY);
    }

    @AfterEach
    void cleanCache() {
        redisTemplate.delete(CACHE_KEY);
    }

    @Test
    void shouldCacheActivityUsingExpectedKeyAndTtl() {
        stubDatabaseActivity();

        activityService.cacheActivity(ACTIVITY_ID);

        String json =
                redisTemplate.opsForValue().get(CACHE_KEY);

        Long ttl = redisTemplate.getExpire(
                CACHE_KEY,
                TimeUnit.SECONDS
        );

        assertNotNull(json);
        assertTrue(
                json.contains("\"activityId\":1001")
        );

        assertNotNull(ttl);
        assertTrue(
                ttl > 0 && ttl <= 259200,
                "活动缓存TTL应不超过3天，实际值：" + ttl
        );
    }

    @Test
    void shouldReturnCachedActivityWithoutQueryingDatabase() {
        redisTemplate.opsForValue().set(
                CACHE_KEY,
                """
                {
                  "activityId": 1001,
                  "activityName": "缓存活动",
                  "desc": "来自Redis",
                  "status": "RUNNING",
                  "prizeDTOList": [],
                  "userDTOList": []
                }
                """
        );

        ActivityDetailDTO result =
                activityService.getActivityDetail(
                        ACTIVITY_ID
                );

        assertNotNull(result);
        assertEquals(
                ACTIVITY_ID,
                result.getActivityId()
        );
        assertEquals(
                "缓存活动",
                result.getActivityName()
        );

        verifyNoInteractions(
                activityMapper,
                activityPrizeMapper,
                activityUserMapper,
                prizeMapper
        );
    }

    @Test
    void shouldLoadDatabaseAndPopulateCacheOnMiss() {
        stubDatabaseActivity();

        ActivityDetailDTO result =
                activityService.getActivityDetail(
                        ACTIVITY_ID
                );

        assertNotNull(result);
        assertEquals(
                ACTIVITY_ID,
                result.getActivityId()
        );

        assertNotNull(
                redisTemplate.opsForValue()
                        .get(CACHE_KEY)
        );

        verify(activityMapper)
                .selectById(ACTIVITY_ID);

        verify(activityPrizeMapper)
                .selectByActivityId(ACTIVITY_ID);

        verify(activityUserMapper)
                .selectByActivityId(ACTIVITY_ID);
    }

    @Test
    void shouldRejectNullActivityIdWhenRebuildingCache() {
        assertThrows(
                ServiceException.class,
                () -> activityService.cacheActivity(null)
        );
    }

    private void stubDatabaseActivity() {
        ActivityDO activity = mock(ActivityDO.class);

        when(activity.getId()).thenReturn(ACTIVITY_ID);
        when(activity.getActivityName())
                .thenReturn("数据库活动");
        when(activity.getDescription())
                .thenReturn("数据库活动描述");
        when(activity.getStatus())
                .thenReturn("RUNNING");

        when(activityMapper.selectById(ACTIVITY_ID))
                .thenReturn(activity);

        when(activityPrizeMapper
                .selectByActivityId(ACTIVITY_ID))
                .thenReturn(List.of());

        when(activityUserMapper
                .selectByActivityId(ACTIVITY_ID))
                .thenReturn(List.of());

        when(prizeMapper.batchSelectByIds(anyList()))
                .thenReturn(List.of());
    }
}
