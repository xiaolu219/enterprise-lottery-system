package com.example.lotterysystem;
import com.example.lotterysystem.service.dto.PageListDTO;
import com.example.lotterysystem.service.dto.PrizeDTO;

import java.util.Collections;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import com.example.lotterysystem.common.config.AppConfig;
import com.example.lotterysystem.common.interceptor.LoginInterceptor;
import com.example.lotterysystem.common.utils.JWTUtil;
import com.example.lotterysystem.controller.PrizeController;
import com.example.lotterysystem.service.PictureService;
import com.example.lotterysystem.service.PrizeService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PrizeController.class)
@Import({AppConfig.class, LoginInterceptor.class})
class PrizeControllerAuthorizationWebMvcTest {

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
    private PrizeService prizeService;

    @MockBean
    private PictureService pictureService;

    @BeforeAll
    static void configureJwtSecret() {
        System.setProperty("JWT_SECRET", TEST_SECRET_BASE64);
    }

    @AfterAll
    static void clearJwtSecret() {
        System.clearProperty("JWT_SECRET");
    }

    private MockMultipartFile buildPrizeParamPart() throws Exception {
        Map<String, Object> paramMap = new HashMap<>();
        paramMap.put("prizeName", "Test Prize");
        paramMap.put("description", "Test Description");
        paramMap.put("price", new BigDecimal("99.99"));
        String paramJson = objectMapper.writeValueAsString(paramMap);
        return new MockMultipartFile(
                "param", "param.json",
                MediaType.APPLICATION_JSON_VALUE,
                paramJson.getBytes(StandardCharsets.UTF_8));
    }

    private MockMultipartFile buildDummyPicFile() {
        return new MockMultipartFile(
                "prizePic", "test.jpg",
                MediaType.IMAGE_JPEG_VALUE,
                "dummy".getBytes(StandardCharsets.UTF_8));
    }

    private PageListDTO<PrizeDTO> stubFindPrizeListSuccess() {
        PrizeDTO dto = new PrizeDTO();
        dto.setPrizeId(1L);
        dto.setName("Test Prize");
        dto.setDescription("A test prize");
        dto.setImageUrl("test.png");
        dto.setPrice(new BigDecimal("99.99"));

        PageListDTO<PrizeDTO> page =
                new PageListDTO<>(1, Collections.singletonList(dto));

        when(prizeService.findPrizeList(any())).thenReturn(page);
        return page;
    }


    // ===== /prize/find-list tests =====

    @Test
    void normalUserShouldNotBeAllowedToFindPrizeList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        mockMvc.perform(get("/prize/find-list")
                        .param("currentPage", "1")
                        .param("pageSize", "10")
                        .header("user_token", normalToken))
                .andExpect(status().isForbidden());

        verify(prizeService, never()).findPrizeList(any());
    }

    @Test
    void adminUserShouldBeAllowedToFindPrizeList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        stubFindPrizeListSuccess();

        mockMvc.perform(get("/prize/find-list")
                        .param("currentPage", "1")
                        .param("pageSize", "10")
                        .header("user_token", adminToken))
                .andExpect(status().isOk());

        verify(prizeService, times(1)).findPrizeList(any());
    }

    @Test
    void unauthenticatedUserShouldReceive401WhenFindingPrizeList() throws Exception {
        mockMvc.perform(get("/prize/find-list")
                        .param("currentPage", "1")
                        .param("pageSize", "10"))
                .andExpect(status().isUnauthorized());

        verify(prizeService, never()).findPrizeList(any());
    }

    @Test
    void tokenWithoutIdentityShouldNotBeAllowedToFindPrizeList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        String token = JWTUtil.genJwt(claims);

        mockMvc.perform(get("/prize/find-list")
                        .param("currentPage", "1")
                        .param("pageSize", "10")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(prizeService, never()).findPrizeList(any());
    }

    @Test
    void tokenWithUnknownIdentityShouldNotBeAllowedToFindPrizeList() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "UNKNOWN_ROLE");
        String token = JWTUtil.genJwt(claims);

        mockMvc.perform(get("/prize/find-list")
                        .param("currentPage", "1")
                        .param("pageSize", "10")
                        .header("user_token", token))
                .andExpect(status().isForbidden());

        verify(prizeService, never()).findPrizeList(any());
    }

    private MockMultipartFile buildDummyFileForUpload() {
        return new MockMultipartFile(
                "file", "test.png",
                MediaType.IMAGE_PNG_VALUE,
                new byte[]{1, 2, 3});
    }

    // ===== /prize/create tests =====

    @Test
    void normalUserShouldNotBeAllowedToCreatePrize() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        when(prizeService.createPrize(any(), any())).thenReturn(100L);

        mockMvc.perform(multipart("/prize/create")
                        .file(buildPrizeParamPart())
                        .file(buildDummyPicFile())
                        .header("user_token", normalToken))
                .andExpect(status().isForbidden());

        verify(prizeService, never()).createPrize(any(), any());
    }

    @Test
    void adminUserShouldBeAllowedToCreatePrize() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        when(prizeService.createPrize(any(), any())).thenReturn(100L);

        mockMvc.perform(multipart("/prize/create")
                        .file(buildPrizeParamPart())
                        .file(buildDummyPicFile())
                        .header("user_token", adminToken))
                .andExpect(status().isOk());

        verify(prizeService, times(1)).createPrize(any(), any());
    }

    // ===== /pic/upload tests =====

    @Test
    void normalUserShouldNotBeAllowedToUploadPicture() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 1001L);
        claims.put("identity", "NORMAL");
        String normalToken = JWTUtil.genJwt(claims);

        when(pictureService.savePicture(any())).thenReturn("uploaded.png");

        mockMvc.perform(multipart("/pic/upload")
                        .file(buildDummyFileForUpload())
                        .header("user_token", normalToken))
                .andExpect(status().isForbidden());

        verify(pictureService, never()).savePicture(any());
    }

    @Test
    void adminUserShouldBeAllowedToUploadPicture() throws Exception {
        Map<String, Object> claims = new HashMap<>();
        claims.put("id", 9001L);
        claims.put("identity", "ADMIN");
        String adminToken = JWTUtil.genJwt(claims);

        when(pictureService.savePicture(any())).thenReturn("uploaded.png");

        mockMvc.perform(multipart("/pic/upload")
                        .file(buildDummyFileForUpload())
                        .header("user_token", adminToken))
                .andExpect(status().isOk());

        verify(pictureService, times(1)).savePicture(any());
    }

    @Test
    void unauthenticatedUserShouldReceive401WhenUploadingPicture() throws Exception {
        when(pictureService.savePicture(any())).thenReturn("uploaded.png");

        mockMvc.perform(multipart("/pic/upload")
                        .file(buildDummyFileForUpload()))
                .andExpect(status().isUnauthorized());

        verify(pictureService, never()).savePicture(any());
    }

}
