package com.example.lotterysystem.common.exception;

public class RabbitPublishException
        extends RuntimeException {

    public RabbitPublishException(
            String message) {
        super(message);
    }

    public RabbitPublishException(
            String message,
            Throwable cause) {
        super(message, cause);
    }
}