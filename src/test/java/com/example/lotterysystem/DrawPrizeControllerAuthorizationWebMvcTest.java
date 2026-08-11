package com.example.lotterysystem;
import com.example.lotterysystem.controller.param.ShowWinningRecordsParam;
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
import static org.mockito.Mockito.when;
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




    // ========== /winning-records/show 条件授权测试 ==========

    // 1. PUBLIC 模式：仅 activityId，无 Token → 200
    @Test
    void publicWinningRecordsShouldBeAccessibleWithoutToken() throws Exception {
        stubGetRecordsSuccess();

        ShowWinningRecordsParam param = new ShowWinningRecordsParam();
        param.setActivityId(1001L);
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/winning-records/show")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk());

        verify(drawPrizeService, times(1)).getRecords(any(ShowWinningRecordsParam.class));
    }

    // 2. PUBLIC 模式：仅 activityId，NORMAL Token → 200
    @Test
    void normalUserShouldBeAllowedToViewPublicWinningRecords() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        stubGetRecordsSuccess();

        ShowWinningRecordsParam param = new ShowWinningRecordsParam();
        param.setActivityId(1001L);
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/winning-records/show")
                        .header("user_token", normalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk());

        verify(drawPrizeService, times(1)).getRecords(any(ShowWinningRecordsParam.class));
    }

    // 3. ADMIN 模式：activityId + prizeId，无 Token → 401 (当前实际为 200，预期失败)
    @Test
    void unauthenticatedUserShouldNotAccessPrizeScopedWinningRecords() throws Exception {
        // 不 stub Service，验证未被调用

        ShowWinningRecordsParam param = new ShowWinningRecordsParam();
        param.setActivityId(1001L);
        param.setPrizeId(2001L);
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/winning-records/show")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isUnauthorized());

        verify(drawPrizeService, never()).getRecords(any(ShowWinningRecordsParam.class));
    }

    // 4. ADMIN 模式：activityId + prizeId，NORMAL Token → 403 (当前实际为 200，预期失败)
    @Test
    void normalUserShouldNotAccessPrizeScopedWinningRecords() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        // 不 stub Service，验证未被调用

        ShowWinningRecordsParam param = new ShowWinningRecordsParam();
        param.setActivityId(1001L);
        param.setPrizeId(2001L);
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/winning-records/show")
                        .header("user_token", normalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        verify(drawPrizeService, never()).getRecords(any(ShowWinningRecordsParam.class));
    }

    // 5. ADMIN 模式：activityId + prizeId，ADMIN Token → 200
    @Test
    void adminUserShouldAccessPrizeScopedWinningRecords() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        stubGetRecordsSuccess();

        ShowWinningRecordsParam param = new ShowWinningRecordsParam();
        param.setActivityId(1001L);
        param.setPrizeId(2001L);
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/winning-records/show")
                        .header("user_token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk());

        verify(drawPrizeService, times(1)).getRecords(any(ShowWinningRecordsParam.class));
    }

    // 6. ADMIN 模式：activityId + prizeId，JWT 无 identity → 403 (当前实际为 200，预期失败)
    @Test
    void tokenWithoutIdentityShouldNotAccessPrizeScopedWinningRecords() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);  // 不包含 "identity"
        String token = JWTUtil.genJwt(claims);

        // 不 stub Service，验证未被调用

        ShowWinningRecordsParam param = new ShowWinningRecordsParam();
        param.setActivityId(1001L);
        param.setPrizeId(2001L);
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/winning-records/show")
                        .header("user_token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        verify(drawPrizeService, never()).getRecords(any(ShowWinningRecordsParam.class));
    }

    // 7. ADMIN 模式：activityId + prizeId，UNKNOWN_ROLE → 403 (当前实际为 200，预期失败)
    @Test
    void unknownIdentityShouldNotAccessPrizeScopedWinningRecords() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "UNKNOWN_ROLE");
        String token = JWTUtil.genJwt(claims);

        // 不 stub Service，验证未被调用

        ShowWinningRecordsParam param = new ShowWinningRecordsParam();
        param.setActivityId(1001L);
        param.setPrizeId(2001L);
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/winning-records/show")
                        .header("user_token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        verify(drawPrizeService, never()).getRecords(any(ShowWinningRecordsParam.class));
    }

    private void stubGetRecordsSuccess() {
        when(drawPrizeService.getRecords(any(ShowWinningRecordsParam.class)))
                .thenReturn(List.of());
    }
}
