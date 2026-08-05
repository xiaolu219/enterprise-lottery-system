package com.example.lotterysystem;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

class SensitiveLoggingPolicyUnitTest {

    private static final Pattern LOGGER_CALL =
            Pattern.compile(
                    """
                    logger\\.
                    (?:trace|debug|info|warn|error)
                    \\s*\\(
                    (?s:.*?)
                    \\);
                    """,
                    Pattern.COMMENTS
            );

    private static final Pattern SENSITIVE_CONTENT =
            Pattern.compile(
                    """
                    (?ix)
                    JacksonUtil\\.writeValueAsString\\s*\\(
                    |
                    \\bpassword\\b
                    |
                    \\bphoneNumber\\b
                    |
                    \\bemail\\b
                    |
                    \\bverificationCode\\b
                    |
                    \\bcaptcha\\b
                    |
                    \\btoken\\b
                    |
                    \\bmessageData\\b
                    |
                    \\bwinnerList\\b
                    |
                    \\buserDTOList\\b
                    |
                    \\bactivityDetailDTO\\b
                    """
            );

    private static final Pattern CONSOLE_OUTPUT =
            Pattern.compile(
                    """
                    System\\.(?:out|err)\\.print
                    |
                    \\.printStackTrace\\s*\\(
                    """,
                    Pattern.COMMENTS
            );

    @Test
    void productionLogsMustNotContainSensitivePayloads()
            throws IOException {

        Path sourceRoot =
                Path.of(
                        "src",
                        "main",
                        "java"
                );

        List<String> violations =
                new ArrayList<>();

        try (Stream<Path> files =
                     Files.walk(sourceRoot)) {

            for (Path file :
                    files.filter(
                                    path ->
                                            path.toString()
                                                    .endsWith(".java")
                            )
                            .toList()) {

                inspectFile(
                        file,
                        violations
                );
            }
        }

        assertTrue(
                violations.isEmpty(),
                () -> """
                        发现可能泄露敏感数据的生产日志：
                        %s
                        """.formatted(
                        String.join(
                                System.lineSeparator(),
                                violations
                        )
                )
        );
    }

    private void inspectFile(
            Path file,
            List<String> violations)
            throws IOException {

        String source =
                Files.readString(file);

        Matcher loggerMatcher =
                LOGGER_CALL.matcher(source);

        while (loggerMatcher.find()) {
            String loggerCall =
                    loggerMatcher.group();

            if (SENSITIVE_CONTENT
                    .matcher(loggerCall)
                    .find()) {

                violations.add(
                        formatViolation(
                                file,
                                source,
                                loggerMatcher.start(),
                                loggerCall
                        )
                );
            }
        }

        Matcher consoleMatcher =
                CONSOLE_OUTPUT.matcher(source);

        while (consoleMatcher.find()) {
            violations.add(
                    formatViolation(
                            file,
                            source,
                            consoleMatcher.start(),
                            consoleMatcher.group()
                    )
            );
        }
    }

    private String formatViolation(
            Path file,
            String source,
            int index,
            String code) {

        long line =
                source.substring(0, index)
                        .chars()
                        .filter(
                                character ->
                                        character == '\n'
                        )
                        .count()
                        + 1;

        String compactCode =
                code.replaceAll(
                        "\\s+",
                        " "
                ).trim();

        return "%s:%d -> %s".formatted(
                file,
                line,
                compactCode
        );
    }
}