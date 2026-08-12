package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.SecretProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SecretProviderUnitTest {

    private static final String TEST_SECRET_NAME =
            "LOTTERY_UNIT_TEST_SECRET_8F53C2";

    @AfterEach
    void clearTestSecret() {
        System.clearProperty(TEST_SECRET_NAME);
    }

    @Test
    void shouldReadAndTrimJvmSystemProperty() {
        System.setProperty(
                TEST_SECRET_NAME,
                "  secure-test-value  "
        );

        String value = SecretProvider.require(TEST_SECRET_NAME);

        assertEquals("secure-test-value", value);
    }

    @Test
    void shouldRejectMissingSecret() {
        System.clearProperty(TEST_SECRET_NAME);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> SecretProvider.require(TEST_SECRET_NAME)
        );

        assertTrue(
                exception.getMessage().contains(TEST_SECRET_NAME)
        );
    }

    @Test
    void shouldRejectBlankSecret() {
        System.setProperty(TEST_SECRET_NAME, "   ");

        assertThrows(
                IllegalStateException.class,
                () -> SecretProvider.require(TEST_SECRET_NAME)
        );
    }
}
