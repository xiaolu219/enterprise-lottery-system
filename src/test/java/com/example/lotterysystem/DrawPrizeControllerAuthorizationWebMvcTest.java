package com.example.lotterysystem;

import com.example.lotterysystem.common.config.AppConfig;
import com.example.lotterysystem.common.interceptor.LoginInterceptor;
import com.example.lotterysystem.common.utils.JWTUtil;
import com.example.lotterysystem.controller.DrawPrizeController;
import com.example.lotterysystem.controller.param.DrawPrizeParam;
import com.example.lotterysystem.service.DrawPrizeService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DrawPrizeController.class)
@Import({AppConfig.class, LoginInterceptor.class})
class DrawPrizeControllerAuthorizationWebMvcTest {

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
    private DrawPrizeService drawPrizeService;

    @BeforeAll
    static void configureJwtSecret() {
        System.setProperty("JWT_SECRET", TEST_SECRET_BASE64);
    }

    @AfterAll
    static void clearJwtSecret() {
        System.clearProperty("JWT_SECRET");
    }

    private DrawPrizeParam buildMinimalValidParam() {
        DrawPrizeParam param = new DrawPrizeParam();
        param.setActivityId(1L);
        param.setPrizeId(10L);
        param.setWinningTime(new Date());

        DrawPrizeParam.Winner winner = new DrawPrizeParam.Winner();
        winner.setUserId(2001L);
        winner.setUserName("Test Winner");
        param.setWinnerList(List.of(winner));

        return param;
    }

    // RED: NORMAL JWT should be rejected
    @Test
    void normalUserShouldNotBeAllowedToDrawPrize() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        doNothing().when(drawPrizeService).drawPrize(any());

        DrawPrizeParam param = buildMinimalValidParam();
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/draw-prize")
                        .header("user_token", normalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        verify(drawPrizeService, never()).drawPrize(any());
    }

    // GREEN: ADMIN JWT should be allowed
    @Test
    void adminUserShouldBeAllowedToDrawPrize() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        doNothing().when(drawPrizeService).drawPrize(any());

        DrawPrizeParam param = buildMinimalValidParam();
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/draw-prize")
                        .header("user_token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk());

        verify(drawPrizeService, times(1)).drawPrize(any());
    }
}
