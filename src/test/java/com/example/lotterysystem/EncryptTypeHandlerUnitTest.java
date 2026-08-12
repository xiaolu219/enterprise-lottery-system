package com.example.lotterysystem;

import com.example.lotterysystem.dao.dataobject.Encrypt;
import com.example.lotterysystem.dao.handler.EncryptTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class EncryptTypeHandlerUnitTest {

    private static final String TEST_AES_KEY = "0123456789abcdef";

    @BeforeAll
    static void configureTestSecret() {
        System.setProperty("DATA_AES_KEY", TEST_AES_KEY);
    }

    @AfterAll
    static void clearTestSecret() {
        System.clearProperty("DATA_AES_KEY");
    }

    @Test
    void shouldEncryptBeforeWritingToDatabase() throws Exception {
        EncryptTypeHandler handler = new EncryptTypeHandler();
        PreparedStatement statement = mock(PreparedStatement.class);
        ArgumentCaptor<String> cipherCaptor =
                ArgumentCaptor.forClass(String.class);

        String plainText = "13800138000";

        handler.setNonNullParameter(
                statement,
                1,
                new Encrypt(plainText),
                JdbcType.VARCHAR
        );

        verify(statement).setString(eq(1), cipherCaptor.capture());

        String cipherText = cipherCaptor.getValue();

        assertNotNull(cipherText);
        assertFalse(cipherText.isBlank());
        assertNotEquals(plainText, cipherText);
    }

    @Test
    void shouldDecryptDatabaseValue() throws Exception {
        EncryptTypeHandler handler = new EncryptTypeHandler();
        PreparedStatement statement = mock(PreparedStatement.class);
        ArgumentCaptor<String> cipherCaptor =
                ArgumentCaptor.forClass(String.class);

        String plainText = "13800138000";

        handler.setNonNullParameter(
                statement,
                1,
                new Encrypt(plainText),
                JdbcType.VARCHAR
        );

        verify(statement).setString(eq(1), cipherCaptor.capture());

        ResultSet resultSet = mock(ResultSet.class);
        when(resultSet.getString("phone_number"))
                .thenReturn(cipherCaptor.getValue());

        Encrypt decrypted = handler.getNullableResult(
                resultSet,
                "phone_number"
        );

        assertNotNull(decrypted);
        assertEquals(plainText, decrypted.getValue());
    }

    @Test
    void shouldReturnNullForNullDatabaseValue() throws Exception {
        EncryptTypeHandler handler = new EncryptTypeHandler();
        ResultSet resultSet = mock(ResultSet.class);

        when(resultSet.getString("phone_number"))
                .thenReturn(null);

        Encrypt result = handler.getNullableResult(
                resultSet,
                "phone_number"
        );

        assertNull(result);
    }
}
