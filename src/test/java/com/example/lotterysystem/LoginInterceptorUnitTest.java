package com.example.lotterysystem;

import com.example.lotterysystem.common.interceptor.LoginInterceptor;
import com.example.lotterysystem.common.utils.JWTUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LoginInterceptorUnitTest {

    private static final String TEST_SECRET_BASE64;

    static {
        byte[] key = "0123456789abcdef0123456789abcdef"
                .getBytes(StandardCharsets.UTF_8);

        TEST_SECRET_BASE64 =
                Base64.getEncoder()
                        .encodeToString(key);
    }

    private static final SecretKey SECRET_KEY =
            Keys.hmacShaKeyFor(
                    Decoders.BASE64.decode(
                            TEST_SECRET_BASE64
                    )
            );

    private static final Long USER_ID = 9001L;

    private static final String IDENTITY =
            "NORMAL";

    private LoginInterceptor interceptor;

    private HttpServletRequest request;

    private HttpServletResponse response;

    @BeforeAll
    static void configureJwtSecret() {
        System.setProperty(
                "JWT_SECRET",
                TEST_SECRET_BASE64
        );
    }

    @AfterAll
    static void clearJwtSecret() {
        System.clearProperty("JWT_SECRET");
    }

    @BeforeEach
    void setUp() {
        interceptor = new LoginInterceptor();
        request = mock(HttpServletRequest.class);
        response = mock(HttpServletResponse.class);
    }

    // ──────────────────────────────────────────
    // Test 1: No token → 401 + reject
    // ──────────────────────────────────────────

    @Test
    void shouldRejectRequestWithoutToken() {
        when(request.getHeader("user_token"))
                .thenReturn(null);

        boolean result =
                interceptor.preHandle(
                        request,
                        response,
                        null
                );

        assertFalse(result);

        verify(response)
                .setStatus(401);
    }

    // ──────────────────────────────────────────
    // Test 2: Tampered token → 401 + reject
    // ──────────────────────────────────────────

    @Test
    void shouldRejectTamperedToken() {
        Map<String, Object> claims =
                new HashMap<>();

        claims.put("id", USER_ID);
        claims.put("identity", IDENTITY);

        String validToken =
                JWTUtil.genJwt(claims);

        String tamperedToken =
                validToken + "x";

        when(request.getHeader("user_token"))
                .thenReturn(tamperedToken);

        boolean result =
                interceptor.preHandle(
                        request,
                        response,
                        null
                );

        assertFalse(result);

        verify(response)
                .setStatus(401);
    }

    // ──────────────────────────────────────────
    // Test 3: Expired token → 401 + reject
    // ──────────────────────────────────────────

    @Test
    void shouldRejectExpiredToken() {
        Date pastExpiration =
                new Date(
                        System.currentTimeMillis()
                                - 60_000L
                );

        Map<String, Object> claims =
                new HashMap<>();

        claims.put("id", USER_ID);
        claims.put("identity", IDENTITY);

        String expiredToken =
                Jwts.builder()
                        .setClaims(claims)
                        .setIssuedAt(
                                new Date(
                                        System
                                                .currentTimeMillis()
                                                - 120_000L
                                )
                        )
                        .setExpiration(
                                pastExpiration
                        )
                        .signWith(SECRET_KEY)
                        .compact();

        when(request.getHeader("user_token"))
                .thenReturn(expiredToken);

        boolean result =
                interceptor.preHandle(
                        request,
                        response,
                        null
                );

        assertFalse(result);

        verify(response)
                .setStatus(401);
    }

    // ──────────────────────────────────────────
    // Test 4: Valid token → allow + no 401
    // ──────────────────────────────────────────

    @Test
    void shouldAllowRequestWithValidToken() {
        Map<String, Object> claims =
                new HashMap<>();

        claims.put("id", USER_ID);
        claims.put("identity", IDENTITY);

        String validToken =
                JWTUtil.genJwt(claims);

        when(request.getHeader("user_token"))
                .thenReturn(validToken);

        boolean result =
                interceptor.preHandle(
                        request,
                        response,
                        null
                );

        assertTrue(result);

        verify(response, never())
                .setStatus(anyInt());
    }
}