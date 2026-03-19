package com.example.lotterysystem.common.utils;

import org.springframework.util.StringUtils;

/**
 * 从 JVM 参数或操作系统环境变量读取敏感配置。
 */
public final class SecretProvider {

    private SecretProvider() {
    }

    public static String require(String name) {
        String value = System.getProperty(name);

        if (!StringUtils.hasText(value)) {
            value = System.getenv(name);
        }

        if (!StringUtils.hasText(value)) {
            throw new IllegalStateException(
                    "Missing required secret: " + name
            );
        }

        return value.trim();
    }
}
