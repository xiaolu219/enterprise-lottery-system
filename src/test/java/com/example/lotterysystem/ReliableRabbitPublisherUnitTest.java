package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.RabbitPublishException;
import com.example.lotterysystem.service.mq.ReliableRabbitPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReliableRabbitPublisherUnitTest {

    private ReliableRabbitPublisher publisher;
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        publisher =
                new ReliableRabbitPublisher();

        rabbitTemplate =
                mock(RabbitTemplate.class);

        ReflectionTestUtils.setField(
                publisher,
                "rabbitTemplate",
                rabbitTemplate
        );

        ReflectionTestUtils.setField(
                publisher,
                "confirmTimeout",
                Duration.ofMillis(50)
        );
    }

    @Test
    void shouldSucceedWhenBrokerAcksRoutableMessage() {
        completeConfirm(
                true,
                null,
                null
        );

        Map<String, String> message =
                Map.of(
                        "messageId",
                        "message-1001"
                );

        assertDoesNotThrow(
                () -> publisher.publish(
                        "exchange",
                        "routing",
                        message,
                        "message-1001"
                )
        );

        verify(rabbitTemplate)
                .convertAndSend(
                        eq("exchange"),
                        eq("routing"),
                        same(message),
                        any(CorrelationData.class)
                );
    }

    @Test
    void shouldRejectBrokerNack() {
        completeConfirm(
                false,
                "broker rejected publish",
                null
        );

        RabbitPublishException exception =
                assertThrows(
                        RabbitPublishException.class,
                        () -> publisher.publish(
                                "exchange",
                                "routing",
                                Map.of(),
                                "message-1001"
                        )
                );

        assertTrue(
                exception.getMessage()
                        .contains("NACK")
        );

        assertTrue(
                exception.getMessage()
                        .contains(
                                "broker rejected publish"
                        )
        );
    }

    @Test
    void shouldRejectReturnedUnroutableMessage() {
        ReturnedMessage returnedMessage =
                new ReturnedMessage(
                        new Message(
                                "body".getBytes(
                                        StandardCharsets.UTF_8
                                ),
                                new MessageProperties()
                        ),
                        312,
                        "NO_ROUTE",
                        "exchange",
                        "missing-routing"
                );

        completeConfirm(
                true,
                null,
                returnedMessage
        );

        RabbitPublishException exception =
                assertThrows(
                        RabbitPublishException.class,
                        () -> publisher.publish(
                                "exchange",
                                "missing-routing",
                                Map.of(),
                                "message-1001"
                        )
                );

        assertTrue(
                exception.getMessage()
                        .contains("无法路由")
        );

        assertTrue(
                exception.getMessage()
                        .contains("NO_ROUTE")
        );
    }

    @Test
    void shouldFailWhenConfirmTimesOut() {
        RabbitPublishException exception =
                assertThrows(
                        RabbitPublishException.class,
                        () -> publisher.publish(
                                "exchange",
                                "routing",
                                Map.of(),
                                "message-1001"
                        )
                );

        assertTrue(
                exception.getMessage()
                        .contains("超时")
        );
    }

    private void completeConfirm(
            boolean ack,
            String reason,
            ReturnedMessage returnedMessage) {

        doAnswer(invocation -> {
            CorrelationData correlationData =
                    invocation.getArgument(3);

            if (returnedMessage != null) {
                correlationData.setReturned(
                        returnedMessage
                );
            }

            correlationData
                    .getFuture()
                    .complete(
                            new CorrelationData.Confirm(
                                    ack,
                                    reason
                            )
                    );

            return null;

        }).when(rabbitTemplate)
                .convertAndSend(
                        anyString(),
                        anyString(),
                        any(Object.class),
                        any(CorrelationData.class)
                );
    }
}