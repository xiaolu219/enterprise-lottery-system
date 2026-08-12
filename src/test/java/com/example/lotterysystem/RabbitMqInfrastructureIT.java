package com.example.lotterysystem;

import com.example.lotterysystem.common.config.DirectRabbitConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.LinkedHashMap;
import java.util.Map;

import static com.example.lotterysystem.common.config.DirectRabbitConfig.DLX_QUEUE_NAME;
import static com.example.lotterysystem.common.config.DirectRabbitConfig.EXCHANGE_NAME;
import static com.example.lotterysystem.common.config.DirectRabbitConfig.QUEUE_NAME;
import static com.example.lotterysystem.common.config.DirectRabbitConfig.ROUTING;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Testcontainers
@SpringBootTest(
        classes = RabbitMqInfrastructureIT.TestApplication.class
)
class RabbitMqInfrastructureIT {

    @Container
    static final RabbitMQContainer RABBITMQ =
            new RabbitMQContainer(
                    DockerImageName.parse(
                            "rabbitmq:3.13-management-alpine"
                    )
            );

    @DynamicPropertySource
    static void configureRabbitMq(
            DynamicPropertyRegistry registry) {

        registry.add(
                "spring.rabbitmq.host",
                RABBITMQ::getHost
        );

        registry.add(
                "spring.rabbitmq.port",
                RABBITMQ::getAmqpPort
        );

        registry.add(
                "spring.rabbitmq.username",
                RABBITMQ::getAdminUsername
        );

        registry.add(
                "spring.rabbitmq.password",
                RABBITMQ::getAdminPassword
        );

        registry.add(
                "spring.rabbitmq.dynamic",
                () -> "true"
        );
    }

    @org.springframework.beans.factory.annotation.Autowired
    private RabbitTemplate rabbitTemplate;

    @org.springframework.beans.factory.annotation.Autowired
    private AmqpAdmin amqpAdmin;

    @BeforeEach
    void clearQueues() {
        assertNotNull(
                amqpAdmin.getQueueProperties(QUEUE_NAME)
        );

        assertNotNull(
                amqpAdmin.getQueueProperties(DLX_QUEUE_NAME)
        );

        amqpAdmin.purgeQueue(QUEUE_NAME, false);
        amqpAdmin.purgeQueue(DLX_QUEUE_NAME, false);
    }

    @Test
    void shouldRouteJsonMessageToDirectQueue() {
        Map<String, String> payload =
                new LinkedHashMap<>();

        payload.put(
                "messageData",
                "{\"activityId\":1001,\"prizeId\":2001}"
        );

        rabbitTemplate.convertAndSend(
                EXCHANGE_NAME,
                ROUTING,
                payload
        );

        Object received =
                rabbitTemplate.receiveAndConvert(
                        QUEUE_NAME,
                        5000
                );

        assertNotNull(received);
        assertInstanceOf(Map.class, received);

        Map<?, ?> receivedMap = (Map<?, ?>) received;

        assertEquals(
                payload.get("messageData"),
                receivedMap.get("messageData")
        );
    }

    @Test
    void shouldDeadLetterExpiredMessage() {
        Map<String, String> payload =
                Map.of(
                        "messageData",
                        "{\"activityId\":1002,\"prizeId\":2002}"
                );

        MessageProperties properties =
                new MessageProperties();

        Message message =
                rabbitTemplate
                        .getMessageConverter()
                        .toMessage(payload, properties);

        message.getMessageProperties()
                .setExpiration("500");

        rabbitTemplate.send(
                EXCHANGE_NAME,
                ROUTING,
                message
        );

        Object deadLetterMessage =
                rabbitTemplate.receiveAndConvert(
                        DLX_QUEUE_NAME,
                        10000
                );

        assertNotNull(
                deadLetterMessage,
                "过期消息应进入死信队列"
        );

        assertInstanceOf(
                Map.class,
                deadLetterMessage
        );

        Map<?, ?> receivedMap =
                (Map<?, ?>) deadLetterMessage;

        assertEquals(
                payload.get("messageData"),
                receivedMap.get("messageData")
        );
    }

    @Configuration(
            proxyBeanMethods = false
    )
    @Import({
            DirectRabbitConfig.class,
            RabbitAutoConfiguration.class
    })
    static class TestApplication {
    }
}
