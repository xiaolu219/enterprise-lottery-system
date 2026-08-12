package com.example.lotterysystem.dao.mapper;

import com.example.lotterysystem.dao.dataobject.FailedMessageDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface FailedMessageMapper {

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

    @Select("""
            SELECT
                id,
                message_id,
                message_data,
                status,
                retry_count,
                last_error,
                created_time,
                updated_time
            FROM failed_message
            WHERE message_id = #{messageId}
            """)
    FailedMessageDO selectByMessageId(
            @Param("messageId")
            String messageId
    );

    @Update("""
            UPDATE failed_message
            SET
                status = 'RETRYING',
                retry_count = retry_count + 1,
                updated_time = NOW()
            WHERE message_id = #{messageId}
              AND status = 'PENDING'
              AND retry_count < #{maxRetryCount}
            """)
    int claimForRetry(
            @Param("messageId")
            String messageId,

            @Param("maxRetryCount")
            int maxRetryCount
    );

    /**
     * 消息仅成功发送回业务队列，
     * 此时不能认为业务已经处理成功。
     */
    @Update("""
            UPDATE failed_message
            SET
                status = 'REQUEUED',
                last_error = NULL,
                updated_time = NOW()
            WHERE message_id = #{messageId}
              AND status = 'RETRYING'
            """)
    int markRequeued(
            @Param("messageId")
            String messageId
    );

    /**
     * 只有业务消费者真正执行成功后，
     * 才能标记为 SUCCEEDED。
     */
    @Update("""
            UPDATE failed_message
            SET
                status = 'SUCCEEDED',
                last_error = NULL,
                updated_time = NOW()
            WHERE message_id = #{messageId}
              AND status IN (
                  'RETRYING',
                  'REQUEUED'
              )
            """)
    int markSucceeded(
            @Param("messageId")
            String messageId
    );

    @Update("""
            UPDATE failed_message
            SET
                status = CASE
                    WHEN retry_count >= #{maxRetryCount}
                        THEN 'FAILED'
                    ELSE 'PENDING'
                END,
                last_error = #{lastError},
                updated_time = NOW()
            WHERE message_id = #{messageId}
              AND status = 'RETRYING'
            """)
    int markRetryFailure(
            @Param("messageId")
            String messageId,

            @Param("lastError")
            String lastError,

            @Param("maxRetryCount")
            int maxRetryCount
    );

    /**
     * 重新投递后的消息再次进入死信队列。
     *
     * 未达到上限：恢复 PENDING；
     * 达到上限：标记 FAILED。
     */
    @Update("""
            UPDATE failed_message
            SET
                message_data = #{messageData},
                status = CASE
                    WHEN retry_count >= #{maxRetryCount}
                        THEN 'FAILED'
                    ELSE 'PENDING'
                END,
                last_error =
                    'Message returned to dead-letter queue',
                updated_time = NOW()
            WHERE message_id = #{messageId}
              AND status IN (
                  'REQUEUED',
                  'RETRYING'
              )
            """)
    int markReturnedToDeadLetter(
            @Param("messageId")
            String messageId,

            @Param("messageData")
            String messageData,

            @Param("maxRetryCount")
            int maxRetryCount
    );
}