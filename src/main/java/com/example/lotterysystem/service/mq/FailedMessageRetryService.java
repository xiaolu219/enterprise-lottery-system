package com.example.lotterysystem.service.mq;

import com.example.lotterysystem.common.utils.JacksonUtil;
import com.example.lotterysystem.dao.dataobject.FailedMessageDO;
import com.example.lotterysystem.dao.mapper.FailedMessageMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;

import static com.example.lotterysystem.common.config.DirectRabbitConfig.EXCHANGE_NAME;
import static com.example.lotterysystem.common.config.DirectRabbitConfig.ROUTING;

@Service
public class FailedMessageRetryService {

    private static final Logger logger =
            LoggerFactory.getLogger(
                    FailedMessageRetryService.class
            );

    private static final int MAX_RETRY_COUNT = 3;

    private static final int MAX_ERROR_LENGTH = 1000;

    @Autowired
    private FailedMessageMapper failedMessageMapper;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    /**
     * 显式重试一条死信。
     *
     * @return true：取得处理权并重新投递；
     *         false：消息不存在、正在处理、已成功、
     *                已失败或已达到重试上限
     */
    public boolean retry(String messageId) {
        if (!StringUtils.hasText(messageId)) {
            throw new IllegalArgumentException(
                    "messageId不能为空"
            );
        }

        int claimed =
                failedMessageMapper.claimForRetry(
                        messageId,
                        MAX_RETRY_COUNT
                );

        if (claimed == 0) {
            logger.info(
                    "死信消息未取得重试权，messageId={}",
                    messageId
            );
            return false;
        }

        FailedMessageDO failedMessage =
                failedMessageMapper
                        .selectByMessageId(messageId);

        if (failedMessage == null) {
            throw new IllegalStateException(
                    "抢占成功后未查询到死信消息："
                            + messageId
            );
        }

        try {
            Map<String, String> message =
                    parseMessage(
                            failedMessage.getMessageData()
                    );

            rabbitTemplate.convertAndSend(
                    EXCHANGE_NAME,
                    ROUTING,
                    message
            );

            int updated =
                    failedMessageMapper
                            .markRequeued(messageId);

            if (updated != 1) {
                throw new IllegalStateException(
                        "死信消息重投状态更新失败："
                                + messageId
                );
            }

            logger.info(
                    "死信消息已重新进入业务队列，messageId={}, retryCount={}",
                    messageId,
                    failedMessage.getRetryCount()
            );

            return true;

        } catch (RuntimeException originalException) {
            String lastError =
                    summarizeError(originalException);

            try {
                failedMessageMapper.markRetryFailure(
                        messageId,
                        lastError,
                        MAX_RETRY_COUNT
                );
            } catch (RuntimeException updateException) {
                originalException.addSuppressed(
                        updateException
                );
            }

            throw originalException;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> parseMessage(
            String storedMessage) {

        if (!StringUtils.hasText(storedMessage)) {
            throw new IllegalArgumentException(
                    "死信消息内容为空"
            );
        }

        Map<String, String> message =
                JacksonUtil.readValue(
                        storedMessage,
                        Map.class
                );

        if (message == null
                || !StringUtils.hasText(
                        message.get("messageData")
                )) {

            throw new IllegalArgumentException(
                    "死信消息缺少messageData"
            );
        }

        return message;
    }

    private String summarizeError(
            RuntimeException exception) {

        String message =
                exception.getClass().getSimpleName()
                        + ": "
                        + String.valueOf(
                                exception.getMessage()
                        );

        if (message.length()
                <= MAX_ERROR_LENGTH) {
            return message;
        }

        return message.substring(
                0,
                MAX_ERROR_LENGTH
        );
    }
}