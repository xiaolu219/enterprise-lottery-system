package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.RabbitPublishException;
import com.example.lotterysystem.service.mq.ReliableRabbitPublisher;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest(
        classes =
                ReliableRabbitPublisherRabbitMqIT
                        .TestConfig.class,
        webEnvironment =
                SpringBootTest.WebEnvironment.NONE
)
@TestPropertySource(
        properties = {
                "lottery.rabbit.publisher-confirm-timeout=5s"
        }
)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ReliableRabbitPublisherRabbitMqIT {

    private static final String TEST_EXCHANGE =
            "ReliablePublisherITExchange";

    private static final String TEST_QUEUE =
            "ReliablePublisherITQueue";

    private static final String TEST_ROUTING =
            "ReliablePublisherITRouting";

    @Container
    static final RabbitMQContainer RABBIT =
            new RabbitMQContainer(
                    DockerImageName.parse(
                            "rabbitmq:3.13-management-alpine"
                    )
            );

    @DynamicPropertySource
    static void rabbitProperties(
            DynamicPropertyRegistry registry) {

        registry.add(
                "test.rabbit.host",
                RABBIT::getHost
        );

        registry.add(
                "test.rabbit.port",
                RABBIT::getAmqpPort
        );

        registry.add(
                "test.rabbit.username",
                RABBIT::getAdminUsername
        );

        registry.add(
                "test.rabbit.password",
                RABBIT::getAdminPassword
        );
    }

    @org.springframework.beans.factory.annotation.Autowired
    private ReliableRabbitPublisher publisher;

    @org.springframework.beans.factory.annotation.Autowired
    private RabbitTemplate rabbitTemplate;

    @org.springframework.beans.factory.annotation.Autowired
    private RabbitAdmin rabbitAdmin;

    @BeforeEach
    void declareTopology() {
        /*
         * 每个测试前重新声明独立拓扑，
         * 避免测试之间遗留消息。
         */
        rabbitAdmin.deleteQueue(TEST_QUEUE);
        rabbitAdmin.deleteExchange(TEST_EXCHANGE);

        DirectExchange exchange =
                new DirectExchange(
                        TEST_EXCHANGE,
                        false,
                        false
                );

        Queue queue =
                new Queue(
                        TEST_QUEUE,
                        false,
                        false,
                        false
                );

        Binding binding =
                BindingBuilder
                        .bind(queue)
                        .to(exchange)
                        .with(TEST_ROUTING);

        rabbitAdmin.declareExchange(exchange);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(binding);
    }

    @AfterEach
    void cleanTopology() {
        rabbitAdmin.deleteQueue(TEST_QUEUE);
        rabbitAdmin.deleteExchange(TEST_EXCHANGE);
    }

    @Test
    @Order(1)
    void shouldReceiveBrokerAckAndRouteMessageToQueue() {
        String messageId =
                "routable-" + UUID.randomUUID();

        Map<String, String> message =
                Map.of(
                        "messageId",
                        messageId,
                        "messageData",
                        """
                        {
                          "activityId": 1001,
                          "prizeId": 2001,
                          "winnerList": []
                        }
                        """
                );

        assertDoesNotThrow(
                () -> publisher.publish(
                        TEST_EXCHANGE,
                        TEST_ROUTING,
                        message,
                        messageId
                )
        );

        Object received =
                rabbitTemplate.receiveAndConvert(
                        TEST_QUEUE
                );

        assertNotNull(
                received,
                "Broker确认后，队列中应能收到消息"
        );

        assertInstanceOf(
                Map.class,
                received
        );

        Map<?, ?> receivedMap =
                (Map<?, ?>) received;

        assertEquals(
                messageId,
                receivedMap.get("messageId")
        );
    }

    @Test
    @Order(2)
    void shouldRejectAckedButUnroutableMessage() {
        String messageId =
                "unroutable-" + UUID.randomUUID();

        RabbitPublishException exception =
                assertThrows(
                        RabbitPublishException.class,
                        () -> publisher.publish(
                                TEST_EXCHANGE,
                                "MissingRoutingKey",
                                Map.of(
                                        "messageId",
                                        messageId
                                ),
                                messageId
                        )
                );

        assertTrue(
                exception.getMessage()
                        .contains("无法路由"),
                exception.getMessage()
        );

        assertTrue(
                exception.getMessage()
                        .contains("NO_ROUTE"),
                exception.getMessage()
        );

        assertNull(
                rabbitTemplate.receiveAndConvert(
                        TEST_QUEUE
                ),
                "不可路由消息不应进入测试队列"
        );
    }

    @Test
    @Order(3)
    void shouldRejectPublishToMissingExchange() {
        String messageId =
                "missing-exchange-"
                        + UUID.randomUUID();

        String missingExchange =
                "MissingExchange-"
                        + UUID.randomUUID();

        RabbitPublishException exception =
                assertThrows(
                        RabbitPublishException.class,
                        () -> publisher.publish(
                                missingExchange,
                                TEST_ROUTING,
                                Map.of(
                                        "messageId",
                                        messageId
                                ),
                                messageId
                        )
                );

        assertTrue(
                exception.getMessage()
                        .contains(messageId),
                exception.getMessage()
        );

        /*
         * 不同 RabbitMQ / Spring AMQP 版本可能表现为：
         *
         * 1. Publisher NACK；
         * 2. Channel shutdown异常；
         * 3. Confirm Future异常。
         *
         * 三种情况都必须统一转换为
         * RabbitPublishException。
         */
    }

    @Configuration(proxyBeanMethods = false)
    static class TestConfig {

        @Bean
        CachingConnectionFactory connectionFactory(
                @Value("${test.rabbit.host}")
                String host,

                @Value("${test.rabbit.port}")
                int port,

                @Value("${test.rabbit.username}")
                String username,

                @Value("${test.rabbit.password}")
                String password) {

            CachingConnectionFactory factory =
                    new CachingConnectionFactory(
                            host,
                            port
                    );

            factory.setUsername(username);
            factory.setPassword(password);
            factory.setVirtualHost("/");

            factory.setPublisherConfirmType(
                    CachingConnectionFactory
                            .ConfirmType
                            .CORRELATED
            );

            factory.setPublisherReturns(true);

            return factory;
        }

        @Bean
        RabbitTemplate rabbitTemplate(
                CachingConnectionFactory
                        connectionFactory) {

            RabbitTemplate template =
                    new RabbitTemplate(
                            connectionFactory
                    );

            template.setMandatory(true);

            template.setMessageConverter(
                    new Jackson2JsonMessageConverter()
            );

            template.setReceiveTimeout(3000L);

            return template;
        }

        @Bean
        RabbitAdmin rabbitAdmin(
                CachingConnectionFactory
                        connectionFactory) {

            return new RabbitAdmin(
                    connectionFactory
            );
        }

        @Bean
        ReliableRabbitPublisher
        reliableRabbitPublisher() {

            /*
             * @Autowired 和 @Value 字段仍会由
             * Spring BeanPostProcessor 注入。
             */
            return new ReliableRabbitPublisher();
        }
    }
}