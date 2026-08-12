package com.example.lotterysystem;

import com.example.lotterysystem.common.config.AppConfig;
import com.example.lotterysystem.common.interceptor.LoginInterceptor;
import com.example.lotterysystem.common.utils.JWTUtil;
import com.example.lotterysystem.controller.ActivityController;
import com.example.lotterysystem.controller.param.CreateActivityParam;
import com.example.lotterysystem.controller.param.CreatePrizeByActivityParam;
import com.example.lotterysystem.controller.param.CreateUserByActivityParam;
import com.example.lotterysystem.service.ActivityService;
import com.example.lotterysystem.service.dto.ActivityDetailDTO;
import com.example.lotterysystem.service.dto.CreateActivityDTO;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.example.lotterysystem.controller.param.PageParam;
import com.example.lotterysystem.service.dto.ActivityDTO;
import com.example.lotterysystem.service.dto.PageListDTO;


@WebMvcTest(ActivityController.class)
@Import({AppConfig.class, LoginInterceptor.class})
class ActivityControllerAuthorizationWebMvcTest {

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
    private ActivityService activityService;

    @BeforeAll
    static void configureJwtSecret() {
        System.setProperty("JWT_SECRET", TEST_SECRET_BASE64);
    }

    @AfterAll
    static void clearJwtSecret() {
        System.clearProperty("JWT_SECRET");
    }

    private CreateActivityParam buildMinimalValidParam() {
        CreateActivityParam param = new CreateActivityParam();
        param.setActivityName("Test Activity");
        param.setDescription("Test Description");

        CreatePrizeByActivityParam prizeParam = new CreatePrizeByActivityParam();
        prizeParam.setPrizeId(1L);
        prizeParam.setPrizeAmount(1L);
        prizeParam.setPrizeTiers("FIRST");
        param.setActivityPrizeList(List.of(prizeParam));

        CreateUserByActivityParam userParam = new CreateUserByActivityParam();
        userParam.setUserId(2001L);
        userParam.setUserName("Test User");
        param.setActivityUserList(List.of(userParam));

        return param;
    }

    private void stubActivityServiceSuccess() {
        CreateActivityDTO dto = new CreateActivityDTO();
        dto.setActivityId(100L);
        when(activityService.createActivity(any())).thenReturn(dto);
    }

    private void stubGetActivityDetailSuccess() {
        ActivityDetailDTO dto = new ActivityDetailDTO();
        dto.setActivityId(1L);
        dto.setActivityName("Test Activity");
        dto.setDesc("Test Description");
        dto.setPrizeDTOList(List.of());
        dto.setUserDTOList(List.of());
        when(activityService.getActivityDetail(any())).thenReturn(dto);
    }

    private void stubFindActivityListSuccess() {
        List<ActivityDTO> emptyRecords = List.of(); // 使用空列表，确保 records 非 null
        PageListDTO<ActivityDTO> pageListDTO = new PageListDTO<>(0, emptyRecords);
        when(activityService.findActivityList(any(PageParam.class))).thenReturn(pageListDTO);
    }

    // 1. NORMAL = 403
    @Test
    void normalUserShouldNotBeAllowedToCreateActivity() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        stubActivityServiceSuccess();

        CreateActivityParam param = buildMinimalValidParam();
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/activity/create")
                        .header("user_token", normalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        verify(activityService, never()).createActivity(any());
    }

    // 2. ADMIN = 200
    @Test
    void adminUserShouldBeAllowedToCreateActivity() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        stubActivityServiceSuccess();

        CreateActivityParam param = buildMinimalValidParam();
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/activity/create")
                        .header("user_token", adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk());

        verify(activityService, times(1)).createActivity(any());
    }

    // 3. No token = 401
    @Test
    void unauthenticatedUserShouldNotBeAllowedToCreateActivity() throws Exception {
        stubActivityServiceSuccess();

        CreateActivityParam param = buildMinimalValidParam();
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/activity/create")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isUnauthorized());

        verify(activityService, never()).createActivity(any());
    }

    // 4. Valid JWT without identity claim = 403
    @Test
    void tokenWithoutIdentityShouldNotBeAllowedToCreateActivity() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        String token = JWTUtil.genJwt(claims);

        stubActivityServiceSuccess();

        CreateActivityParam param = buildMinimalValidParam();
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/activity/create")
                        .header("user_token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        verify(activityService, never()).createActivity(any());
    }

    // 5. Valid JWT with unknown identity = 403
    @Test
    void tokenWithUnknownIdentityShouldNotBeAllowedToCreateActivity() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "UNKNOWN_ROLE");
        String token = JWTUtil.genJwt(claims);

        stubActivityServiceSuccess();

        CreateActivityParam param = buildMinimalValidParam();
        String requestBody = objectMapper.writeValueAsString(param);

        mockMvc.perform(post("/activity/create")
                        .header("user_token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isForbidden());

        verify(activityService, never()).createActivity(any());
    }

    // ===== /activity-detail/find tests =====

    // 1. NORMAL = 403
    @Test
    void normalUserShouldNotBeAllowedToFindActivityDetail() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        mockMvc.perform(get("/activity-detail/find")
                        .param("activityId", "1")
                        .header("user_token", normalToken))
                .andExpect(status().isForbidden());

        verify(activityService, never()).getActivityDetail(any());
    }

    // 2. ADMIN = 200
    @Test
    void adminUserShouldBeAllowedToFindActivityDetail() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        stubGetActivityDetailSuccess();

        mockMvc.perform(get("/activity-detail/find")
                        .param("activityId", "1")
                        .header("user_token", adminToken))
                .andExpect(status().isOk());

        verify(activityService, times(1)).getActivityDetail(any());
    }

    // 3. No token = 401
    @Test
    void unauthenticatedUserShouldReceive401WhenFindingActivityDetail() throws Exception {
        mockMvc.perform(get("/activity-detail/find")
                        .param("activityId", "1"))
                .andExpect(status().isUnauthorized());

        verify(activityService, never()).getActivityDetail(any());
    }

    // 4. Valid JWT without identity claim = 403
    @Test
    void tokenWithoutIdentityShouldNotBeAllowedToFindActivityDetail() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        String token = JWTUtil.genJwt(claims);

        mockMvc.perform(get("/activity-detail/find")
                        .param("activityId", "1")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(activityService, never()).getActivityDetail(any());
    }

    // 5. Valid JWT with unknown identity = 403
    @Test
    void tokenWithUnknownIdentityShouldNotBeAllowedToFindActivityDetail() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "UNKNOWN_ROLE");
        String token = JWTUtil.genJwt(claims);

        mockMvc.perform(get("/activity-detail/find")
                        .param("activityId", "1")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(activityService, never()).getActivityDetail(any());
    }



    // ========== /activity/find-list 授权测试 ==========

    // 1. 无 Token → 401
    @Test
    void unauthenticatedUserShouldReceive401WhenFindingActivityList() throws Exception {
        // 不 stub Service，验证未被调用

        mockMvc.perform(get("/activity/find-list"))
                .andExpect(status().isUnauthorized());

        verify(activityService, never()).findActivityList(any(PageParam.class));
    }

    // 2. NORMAL → 403
    @Test
    void normalUserShouldNotBeAllowedToFindActivityList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        // 不 stub Service，验证未被调用

        mockMvc.perform(get("/activity/find-list")
                        .header("user_token", normalToken))
                .andExpect(status().isForbidden());

        verify(activityService, never()).findActivityList(any(PageParam.class));
    }

    // 3. ADMIN → 200（唯一需要 stub 的场景）
    @Test
    void adminUserShouldBeAllowedToFindActivityList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        stubFindActivityListSuccess(); // 构造最小合法返回值，records 非 null

        mockMvc.perform(get("/activity/find-list")
                        .header("user_token", adminToken))
                .andExpect(status().isOk());

        verify(activityService, times(1)).findActivityList(any(PageParam.class));
    }

    // 4. 有效 JWT 但无 identity → 403
    @Test
    void tokenWithoutIdentityShouldNotBeAllowedToFindActivityList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);  // 注意：不包含 "identity"
        String token = JWTUtil.genJwt(claims);

        // 不 stub Service，验证未被调用

        mockMvc.perform(get("/activity/find-list")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(activityService, never()).findActivityList(any(PageParam.class));
    }

    // 5. UNKNOWN_ROLE → 403
    @Test
    void tokenWithUnknownIdentityShouldNotBeAllowedToFindActivityList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "UNKNOWN_ROLE");
        String token = JWTUtil.genJwt(claims);

        // 不 stub Service，验证未被调用

        mockMvc.perform(get("/activity/find-list")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(activityService, never()).findActivityList(any(PageParam.class));
    }
}
