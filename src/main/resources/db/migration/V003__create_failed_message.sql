CREATE TABLE failed_message (
    id BIGINT UNSIGNED
        NOT NULL AUTO_INCREMENT,

    message_id VARCHAR(128)
        NOT NULL,

    message_data LONGTEXT
        NOT NULL,

    status VARCHAR(32)
        NOT NULL DEFAULT 'PENDING',

    retry_count INT UNSIGNED
        NOT NULL DEFAULT 0,

    last_error VARCHAR(1000)
        NULL,

    created_time DATETIME
        NOT NULL DEFAULT CURRENT_TIMESTAMP,

    updated_time DATETIME
        NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP,

    PRIMARY KEY (id),

    UNIQUE INDEX uk_failed_message_id (
        message_id
    ),

    INDEX idx_failed_message_status (
        status,
        updated_time
    )
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci;