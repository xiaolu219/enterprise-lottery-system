package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.service.ActivityService;
import com.example.lotterysystem.service.activitystatus.ActivityStatusManager;
import com.example.lotterysystem.service.activitystatus.impl.ActivityStatusManagerImpl;
import com.example.lotterysystem.service.activitystatus.operater.AbstractActivityOperator;
import com.example.lotterysystem.service.dto.ConvertActivityStatusDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@Testcontainers
@JdbcTest
@AutoConfigureTestDatabase(
        replace = AutoConfigureTestDatabase.Replace.NONE
)
@Import(ActivityStatusRollbackMySqlIT.TestConfig.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ActivityStatusRollbackMySqlIT {

    @Container
    static final MySQLContainer MYSQL =
            new MySQLContainer("mysql:8.4.2")
                    .withDatabaseName("lottery_integration_test")
                    .withUsername("lottery_test")
                    .withPassword("lottery_test_password");

    @DynamicPropertySource
    static void configureDataSource(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.datasource.url",
                MYSQL::getJdbcUrl
        );

        registry.add(
                "spring.datasource.username",
                MYSQL::getUsername
        );

        registry.add(
                "spring.datasource.password",
                MYSQL::getPassword
        );

        registry.add(
                "spring.datasource.driver-class-name",
                MYSQL::getDriverClassName
        );
    }

    @Autowired
    private ActivityStatusManager activityStatusManager;

    @Autowired
    private ActivityService activityService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void prepareDatabase() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS tx_probe (
                    id BIGINT PRIMARY KEY,
                    note VARCHAR(100) NOT NULL
                )
                """);

        jdbcTemplate.update("DELETE FROM tx_probe");
    }

    @Test
    void shouldRollbackRealMySqlWriteWhenOperatorFails() {
        ConvertActivityStatusDTO dto =
                new ConvertActivityStatusDTO();

        dto.setActivityId(1001L);

        assertThrows(
                ServiceException.class,
                () -> activityStatusManager
                        .rollbackHandlerEvent(dto)
        );

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tx_probe",
                Integer.class
        );

        assertEquals(0, rowCount);

        verify(activityService, never())
                .cacheActivity(anyLong());
    }

    @TestConfiguration
    static class TestConfig {

        @Bean
        ActivityService activityService() {
            return mock(ActivityService.class);
        }

        @Bean
        AbstractActivityOperator databaseThenFailOperator(
                JdbcTemplate jdbcTemplate) {

            return new AbstractActivityOperator() {

                @Override
                public Integer sequence() {
                    return 1;
                }

                @Override
                public Boolean needConvert(
                        ConvertActivityStatusDTO dto) {
                    return true;
                }

                @Override
                public Boolean convert(
                        ConvertActivityStatusDTO dto) {

                    jdbcTemplate.update(
                            """
                            INSERT INTO tx_probe(id, note)
                            VALUES (?, ?)
                            """,
                            1L,
                            "must be rolled back"
                    );

                    return false;
                }
            };
        }

        @Bean
        ActivityStatusManager activityStatusManager(
                ActivityService activityService,
                AbstractActivityOperator operator) {

            ActivityStatusManagerImpl manager =
                    new ActivityStatusManagerImpl();

            ReflectionTestUtils.setField(
                    manager,
                    "activityService",
                    activityService
            );

            @SuppressWarnings("unchecked")
            Map<String, AbstractActivityOperator> operatorMap =
                    (Map<String, AbstractActivityOperator>)
                            ReflectionTestUtils.getField(
                                    manager,
                                    "operatorMap"
                            );

            if (operatorMap == null) {
                throw new IllegalStateException(
                        "无法取得 operatorMap"
                );
            }

            operatorMap.clear();
            operatorMap.put(
                    "databaseThenFailOperator",
                    operator
            );

            return manager;
        }
    }
}
