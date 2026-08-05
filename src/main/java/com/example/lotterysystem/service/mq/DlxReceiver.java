package com.example.lotterysystem.service.mq;

import com.example.lotterysystem.common.utils.JacksonUtil;
import com.example.lotterysystem.dao.mapper.FailedMessageMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

import static com.example.lotterysystem.common.config.DirectRabbitConfig.DLX_QUEUE_NAME;

@Component
@RabbitListener(queues = DLX_QUEUE_NAME)
public class DlxReceiver {

    private static final Logger logger =
            LoggerFactory.getLogger(DlxReceiver.class);

    private static final String PENDING_STATUS =
            "PENDING";

    @Autowired
    private FailedMessageMapper failedMessageMapper;

    @RabbitHandler
    public void process(
            Map<String, String> message) {

        String messageData =
                JacksonUtil.writeValueAsString(
                        message
                );

        String messageId =
                resolveMessageId(
                        message,
                        messageData
                );

        int inserted =
                failedMessageMapper.insertIgnore(
                        messageId,
                        messageData,
                        PENDING_STATUS
                );

        if (inserted > 0) {
            logger.warn(
                    "死信消息已持久化，messageId={}, status={}",
                    messageId,
                    PENDING_STATUS
            );
            return;
        }

        logger.info(
                "死信消息已存在，忽略重复写入，messageId={}",
                messageId
        );
    }

    /**
     * 新消息使用生产者生成的 messageId。
     *
     * 兼容历史消息：缺少 messageId 时，
     * 使用完整消息内容的 SHA-256 生成稳定标识。
     */
    private String resolveMessageId(
            Map<String, String> message,
            String messageData) {

        String messageId =
                message.get("messageId");

        if (StringUtils.hasText(messageId)) {
            return messageId;
        }

        try {
            byte[] digest =
                    MessageDigest
                            .getInstance("SHA-256")
                            .digest(
                                    messageData.getBytes(
                                            StandardCharsets.UTF_8
                                    )
                            );

            return "legacy-"
                    + HexFormat.of()
                    .formatHex(digest);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(
                    "当前JDK不支持SHA-256",
                    e
            );
        }
    }
}