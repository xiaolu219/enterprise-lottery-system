package com.example.lotterysystem;

import com.example.lotterysystem.dao.mapper.FailedMessageMapper;
import com.example.lotterysystem.service.mq.DlxReceiver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DlxReceiverUnitTest {

    private DlxReceiver receiver;
    private FailedMessageMapper failedMessageMapper;

    @BeforeEach
    void setUp() {
        receiver = new DlxReceiver();

        failedMessageMapper =
                mock(FailedMessageMapper.class);

        ReflectionTestUtils.setField(
                receiver,
                "failedMessageMapper",
                failedMessageMapper
        );
    }

    @Test
    void shouldPersistDeadLetterWithoutRepublishing() {
        when(failedMessageMapper.insertIgnore(
                anyString(),
                anyString(),
                eq("PENDING")
        )).thenReturn(1);

        receiver.process(
                deadLetter(
                        "failed-message-1001"
                )
        );

        ArgumentCaptor<String> payloadCaptor =
                ArgumentCaptor.forClass(
                        String.class
                );

        verify(failedMessageMapper)
                .insertIgnore(
                        eq("failed-message-1001"),
                        payloadCaptor.capture(),
                        eq("PENDING")
                );

        assertTrue(
                payloadCaptor.getValue()
                        .contains(
                                "\"messageId\":" +
                                "\"failed-message-1001\""
                        )
        );

        boolean containsRabbitTemplate =
                Arrays.stream(
                        DlxReceiver.class
                                .getDeclaredFields()
                ).anyMatch(field ->
                        RabbitTemplate.class
                                .isAssignableFrom(
                                        field.getType()
                                )
                );

        assertFalse(
                containsRabbitTemplate,
                "死信消费者不应依赖RabbitTemplate自动重投"
        );
    }

    @Test
    void shouldGenerateStableIdForLegacyMessage() {
        when(failedMessageMapper.insertIgnore(
                anyString(),
                anyString(),
                eq("PENDING")
        )).thenReturn(1);

        Map<String, String> legacyMessage =
                Map.of(
                        "messageData",
                        """
                        {
                          "activityId": 1001,
                          "prizeId": 2001,
                          "winnerList": []
                        }
                        """
                );

        receiver.process(legacyMessage);
        receiver.process(legacyMessage);

        ArgumentCaptor<String> idCaptor =
                ArgumentCaptor.forClass(
                        String.class
                );

        verify(failedMessageMapper, times(2))
                .insertIgnore(
                        idCaptor.capture(),
                        anyString(),
                        eq("PENDING")
                );

        assertEquals(
                idCaptor.getAllValues().get(0),
                idCaptor.getAllValues().get(1)
        );

        assertTrue(
                idCaptor.getValue()
                        .startsWith("legacy-")
        );
    }

    @Test
    void shouldTreatDuplicateDeadLetterAsHandled() {
        when(failedMessageMapper.insertIgnore(
                anyString(),
                anyString(),
                eq("PENDING")
        )).thenReturn(0);

        receiver.process(
                deadLetter(
                        "failed-message-1001"
                )
        );

        verify(failedMessageMapper)
                .insertIgnore(
                        eq("failed-message-1001"),
                        anyString(),
                        eq("PENDING")
                );
    }

    private Map<String, String> deadLetter(
            String messageId) {

        return Map.of(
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
    }
}