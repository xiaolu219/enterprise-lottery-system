package com.example.lotterysystem;

import com.example.lotterysystem.dao.dataobject.FailedMessageDO;
import com.example.lotterysystem.dao.mapper.FailedMessageMapper;
import com.example.lotterysystem.service.mq.FailedMessageRetryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static com.example.lotterysystem.common.config.DirectRabbitConfig.EXCHANGE_NAME;
import static com.example.lotterysystem.common.config.DirectRabbitConfig.ROUTING;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class FailedMessageRetryServiceUnitTest {

    private FailedMessageRetryService service;
    private FailedMessageMapper failedMessageMapper;
    private RabbitTemplate rabbitTemplate;

    @BeforeEach
    void setUp() {
        service = new FailedMessageRetryService();

        failedMessageMapper =
                mock(FailedMessageMapper.class);

        rabbitTemplate =
                mock(RabbitTemplate.class);

        ReflectionTestUtils.setField(
                service,
                "failedMessageMapper",
                failedMessageMapper
        );

        ReflectionTestUtils.setField(
                service,
                "rabbitTemplate",
                rabbitTemplate
        );
    }

    @Test
    void shouldIgnoreMessageThatCannotBeClaimed() {
        when(failedMessageMapper.claimForRetry(
                "message-1001",
                3
        )).thenReturn(0);

        assertFalse(
                service.retry("message-1001")
        );

        verify(failedMessageMapper, never())
                .selectByMessageId(anyString());

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void shouldRepublishClaimedMessageAndMarkRequeued() {
        when(failedMessageMapper.claimForRetry(
                "message-1001",
                3
        )).thenReturn(1);

        when(failedMessageMapper.selectByMessageId(
                "message-1001"
        )).thenReturn(
                failedMessage(
                        validStoredMessage(),
                        1
                )
        );

        when(failedMessageMapper.markRequeued(
                "message-1001"
        )).thenReturn(1);

        assertTrue(
                service.retry("message-1001")
        );

        verify(rabbitTemplate)
                .convertAndSend(
                        eq(EXCHANGE_NAME),
                        eq(ROUTING),
                        argThat((Object message) ->
                                message instanceof Map
                                        && "message-1001"
                                        .equals(
                                                ((Map<?, ?>) message)
                                                        .get("messageId")
                                        )
                        )
                );

        verify(failedMessageMapper)
                .markRequeued("message-1001");

        verify(failedMessageMapper, never())
                .markSucceeded(anyString());
    }

    @Test
    void shouldRecordFailureWhenRepublishFails() {
        RuntimeException originalFailure =
                new RuntimeException(
                        "simulated broker failure"
                );

        when(failedMessageMapper.claimForRetry(
                "message-1001",
                3
        )).thenReturn(1);

        when(failedMessageMapper.selectByMessageId(
                "message-1001"
        )).thenReturn(
                failedMessage(
                        validStoredMessage(),
                        1
                )
        );

        doThrow(originalFailure)
                .when(rabbitTemplate)
                .convertAndSend(
                        eq(EXCHANGE_NAME),
                        eq(ROUTING),
                        any(Object.class)
                );

        RuntimeException thrown =
                assertThrows(
                        RuntimeException.class,
                        () -> service.retry(
                                "message-1001"
                        )
                );

        assertSame(originalFailure, thrown);

        verify(failedMessageMapper)
                .markRetryFailure(
                        eq("message-1001"),
                        contains(
                                "simulated broker failure"
                        ),
                        eq(3)
                );

        verify(failedMessageMapper, never())
                .markSucceeded(anyString());
    }

    @Test
    void shouldRecordMalformedStoredMessage() {
        when(failedMessageMapper.claimForRetry(
                "message-1001",
                3
        )).thenReturn(1);

        when(failedMessageMapper.selectByMessageId(
                "message-1001"
        )).thenReturn(
                failedMessage(
                        "{invalid-json",
                        1
                )
        );

        assertThrows(
                RuntimeException.class,
                () -> service.retry("message-1001")
        );

        verifyNoInteractions(rabbitTemplate);

        verify(failedMessageMapper)
                .markRetryFailure(
                        eq("message-1001"),
                        anyString(),
                        eq(3)
                );
    }

    @Test
    void shouldRejectBlankMessageId() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.retry(" ")
        );

        verifyNoInteractions(
                failedMessageMapper,
                rabbitTemplate
        );
    }

    private FailedMessageDO failedMessage(
            String messageData,
            int retryCount) {

        FailedMessageDO failedMessage =
                new FailedMessageDO();

        failedMessage.setMessageId(
                "message-1001"
        );

        failedMessage.setMessageData(
                messageData
        );

        failedMessage.setStatus(
                "RETRYING"
        );

        failedMessage.setRetryCount(
                retryCount
        );

        return failedMessage;
    }

    private String validStoredMessage() {
        return """
                {
                  "messageId": "message-1001",
                  "messageData": "{\\"activityId\\":1001,\\"prizeId\\":2001,\\"winnerList\\":[]}"
                }
                """;
    }
}