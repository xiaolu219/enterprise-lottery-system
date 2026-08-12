package com.example.lotterysystem;

/**
 * Created with IntelliJ IDEA.
 * Description:
 * User: xiaolu
 * Date: 2026-08-10
 * Time: 22:32
 */


import com.example.lotterysystem.common.config.AppConfig;
import com.example.lotterysystem.common.interceptor.LoginInterceptor;
import com.example.lotterysystem.common.utils.JWTUtil;
import com.example.lotterysystem.controller.UserController;
import com.example.lotterysystem.service.UserService;
import com.example.lotterysystem.service.VerificationCodeService;
import com.example.lotterysystem.service.dto.UserDTO;
import com.example.lotterysystem.service.enums.UserIdentityEnum;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import({AppConfig.class, LoginInterceptor.class})
class UserControllerAuthorizationWebMvcTest {

    private static final String TEST_SECRET_BASE64;

    static {
        byte[] key = "0123456789abcdef0123456789abcdef"
                .getBytes(StandardCharsets.UTF_8);
        TEST_SECRET_BASE64 = Base64.getEncoder().encodeToString(key);
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private UserService userService;

    @MockBean
    private VerificationCodeService verificationCodeService;

    @BeforeAll
    static void configureJwtSecret() {
        System.setProperty("JWT_SECRET", TEST_SECRET_BASE64);
    }

    @AfterAll
    static void clearJwtSecret() {
        System.clearProperty("JWT_SECRET");
    }

    private void stubFindUserListSuccess() {
        UserDTO dto = new UserDTO();
        dto.setUserId(2001L);
        dto.setUserName("Test User");
        dto.setIdentity(UserIdentityEnum.NORMAL);
        when(userService.findUserInfo(any())).thenReturn(Collections.singletonList(dto));
    }

    // ===== /base-user/find-list tests =====

    // 1. NORMAL = 403
    @Test
    void normalUserShouldNotBeAllowedToFindUserList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        stubFindUserListSuccess();

        mockMvc.perform(get("/base-user/find-list")
                        .param("identity", "NORMAL")
                        .header("user_token", normalToken))
                .andExpect(status().isForbidden());

        verify(userService, never()).findUserInfo(any());
    }

    // 2. ADMIN = 200
    @Test
    void adminUserShouldBeAllowedToFindUserList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        stubFindUserListSuccess();

        mockMvc.perform(get("/base-user/find-list")
                        .param("identity", "NORMAL")
                        .header("user_token", adminToken))
                .andExpect(status().isOk());

        verify(userService, times(1)).findUserInfo(any());
    }

    // 3. No token = 401
    @Test
    void unauthenticatedUserShouldReceive401() throws Exception {
        stubFindUserListSuccess();

        mockMvc.perform(get("/base-user/find-list")
                        .param("identity", "NORMAL"))
                .andExpect(status().isUnauthorized());

        verify(userService, never()).findUserInfo(any());
    }

    // 4. Valid JWT without identity claim = 403
    @Test
    void tokenWithoutIdentityShouldBeForbidden() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        String token = JWTUtil.genJwt(claims);

        stubFindUserListSuccess();

        mockMvc.perform(get("/base-user/find-list")
                        .param("identity", "NORMAL")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(userService, never()).findUserInfo(any());
    }

    // 5. Valid JWT with unknown identity = 403
    @Test
    void tokenWithUnknownIdentityShouldBeForbidden() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "UNKNOWN_ROLE");
        String token = JWTUtil.genJwt(claims);

        stubFindUserListSuccess();

        mockMvc.perform(get("/base-user/find-list")
                        .param("identity", "NORMAL")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(userService, never()).findUserInfo(any());
    }
}
