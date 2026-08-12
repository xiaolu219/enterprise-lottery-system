package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.JWTUtil;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JWTUtilUnitTest {

    @BeforeAll
    static void configureTestSecret() {
        byte[] key = "0123456789abcdef0123456789abcdef"
                .getBytes(StandardCharsets.UTF_8);

        System.setProperty(
                "JWT_SECRET",
                Base64.getEncoder().encodeToString(key)
        );
    }

    @AfterAll
    static void clearTestSecret() {
        System.clearProperty("JWT_SECRET");
    }

    @Test
    void shouldGenerateAndParseJwt() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "USER");

        String token = JWTUtil.genJwt(claims);
        Claims parsedClaims = JWTUtil.parseJWT(token);

        assertNotNull(token);
        assertFalse(token.isBlank());
        assertNotNull(parsedClaims);
        assertEquals("1001", String.valueOf(parsedClaims.get("id")));
        assertEquals("USER", parsedClaims.get("identity"));
    }

    @Test
    void shouldRejectTamperedJwt() {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);

        String token = JWTUtil.genJwt(claims);
        String tamperedToken = token + "x";

        Claims parsedClaims = JWTUtil.parseJWT(tamperedToken);

        assertNull(parsedClaims);
    }
    @Test
    void shouldExtractLongUserIdFromProductionClaim() {
        long userId = 3_000_000_000L;

        Map<String, Object> claims = new HashMap<>();
        claims.put("id", userId);

        String token = JWTUtil.genJwt(claims);

        Long extractedUserId =
                JWTUtil.getUserIdFromToken(token);

        assertEquals(
                Long.valueOf(userId),
                extractedUserId
        );
    }
}
