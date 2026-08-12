package com.example.lotterysystem.service.mq;

import com.example.lotterysystem.common.exception.RabbitPublishException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class ReliableRabbitPublisher {

    private static final Logger logger =
            LoggerFactory.getLogger(
                    ReliableRabbitPublisher.class
            );

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Value(
            "${lottery.rabbit.publisher-confirm-timeout:5s}"
    )
    private Duration confirmTimeout =
            Duration.ofSeconds(5);

    /**
     * 发送消息并等待 RabbitMQ Broker 确认。
     *
     * 成功条件：
     * 1. 在超时时间内收到 Publisher ACK；
     * 2. 消息没有通过 mandatory 机制被退回。
     */
    public void publish(
            String exchange,
            String routingKey,
            Object message,
            String messageId) {

        validateArguments(
                exchange,
                routingKey,
                message,
                messageId
        );

        CorrelationData correlationData =
                new CorrelationData(messageId);

        try {
            rabbitTemplate.convertAndSend(
                    exchange,
                    routingKey,
                    message,
                    correlationData
            );

            CorrelationData.Confirm confirm =
                    correlationData
                            .getFuture()
                            .get(
                                    Math.max(
                                            1L,
                                            confirmTimeout
                                                    .toMillis()
                                    ),
                                    TimeUnit.MILLISECONDS
                            );

            /*
             * 当同时启用 Confirm 和 Return 时，
             * Return 信息会在 Confirm Future 完成前写入。
             */
            ReturnedMessage returnedMessage =
                    correlationData.getReturned();

            if (returnedMessage != null) {
                throw new RabbitPublishException(
                        "RabbitMQ消息无法路由，messageId="
                                + messageId
                                + ", exchange="
                                + returnedMessage
                                .getExchange()
                                + ", routingKey="
                                + returnedMessage
                                .getRoutingKey()
                                + ", replyCode="
                                + returnedMessage
                                .getReplyCode()
                                + ", replyText="
                                + returnedMessage
                                .getReplyText()
                );
            }

            if (!confirm.isAck()) {
                throw new RabbitPublishException(
                        "RabbitMQ Broker返回NACK，messageId="
                                + messageId
                                + ", cause="
                                + confirm.getReason()
                );
            }

            logger.info(
                    "RabbitMQ消息发布确认成功，messageId={}, exchange={}, routingKey={}",
                    messageId,
                    exchange,
                    routingKey
            );

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new RabbitPublishException(
                    "等待RabbitMQ发布确认时线程被中断，messageId="
                            + messageId,
                    e
            );

        } catch (TimeoutException e) {
            throw new RabbitPublishException(
                    "等待RabbitMQ发布确认超时，messageId="
                            + messageId
                            + ", timeout="
                            + confirmTimeout,
                    e
            );

        } catch (ExecutionException e) {
            throw new RabbitPublishException(
                    "取得RabbitMQ发布确认失败，messageId="
                            + messageId,
                    e.getCause() == null
                            ? e
                            : e.getCause()
            );

        } catch (RabbitPublishException e) {
            throw e;

        } catch (RuntimeException e) {
            throw new RabbitPublishException(
                    "RabbitMQ消息发送异常，messageId="
                            + messageId,
                    e
            );
        }
    }

    private void validateArguments(
            String exchange,
            String routingKey,
            Object message,
            String messageId) {

        if (!StringUtils.hasText(exchange)) {
            throw new IllegalArgumentException(
                    "exchange不能为空"
            );
        }

        if (!StringUtils.hasText(routingKey)) {
            throw new IllegalArgumentException(
                    "routingKey不能为空"
            );
        }

        if (message == null) {
            throw new IllegalArgumentException(
                    "message不能为空"
            );
        }

        if (!StringUtils.hasText(messageId)) {
            throw new IllegalArgumentException(
                    "messageId不能为空"
            );
        }
    }
}