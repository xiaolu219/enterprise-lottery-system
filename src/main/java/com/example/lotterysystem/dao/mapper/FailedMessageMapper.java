package com.example.lotterysystem.dao.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface FailedMessageMapper {

    /**
     * 幂等保存死信消息。
     *
     * message_id 已存在时不覆盖原始消息，
     * 避免 RabbitMQ 重投造成重复记录。
     *
     * @return 1：首次写入；0：消息已存在
     */
    @Insert("""
            INSERT INTO failed_message (
                message_id,
                message_data,
                status,
                retry_count,
                created_time,
                updated_time
            )
            VALUES (
                #{messageId},
                #{messageData},
                #{status},
                0,
                NOW(),
                NOW()
            )
            ON DUPLICATE KEY UPDATE
                updated_time = updated_time
            """)
    int insertIgnore(
            @Param("messageId")
            String messageId,

            @Param("messageData")
            String messageData,

            @Param("status")
            String status
    );
}