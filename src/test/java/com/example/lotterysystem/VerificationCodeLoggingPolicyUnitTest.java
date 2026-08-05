package com.example.lotterysystem;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class VerificationCodeLoggingPolicyUnitTest {

    private static final Path SOURCE_PATH =
            Path.of(
                    "src",
                    "main",
                    "java",
                    "com",
                    "example",
                    "lotterysystem",
                    "service",
                    "impl",
                    "VerificationCodeServiceImpl.java"
            );

    @Test
    void verificationCodeMustNotBeWrittenToLogs()
            throws IOException {

        String source =
                Files.readString(
                        SOURCE_PATH,
                        StandardCharsets.UTF_8
                );

        assertFalse(
                source.contains(
                        "logger.info(\"验证码：{}\", code)"
                ),
                "禁止将真实验证码写入生产日志"
        );
    }

    @Test
    void emailSubjectContainingPhoneMustNotBeWrittenToLogs()
            throws IOException {

        String source =
                Files.readString(
                        SOURCE_PATH,
                        StandardCharsets.UTF_8
                );

        assertFalse(
                source.contains(
                        "logger.info(\"验证码邮件已发送，QQ邮箱标题：{}\", emailSubject)"
                ),
                "邮件标题包含手机号，禁止完整写入生产日志"
        );
    }

    @Test
    void unusedShortCodeVariableShouldBeRemoved()
            throws IOException {

        String source =
                Files.readString(
                        SOURCE_PATH,
                        StandardCharsets.UTF_8
                );

        assertFalse(
                source.contains(
                        "String shortCode = code.substring(0, 2)"
                ),
                "shortCode 已无用途，应删除残留代码"
        );
    }
}