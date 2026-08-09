package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.JWTUtil;
import com.example.lotterysystem.controller.param.ShortMessageLoginParam;
import com.example.lotterysystem.dao.dataobject.Encrypt;
import com.example.lotterysystem.dao.dataobject.UserDO;
import com.example.lotterysystem.dao.mapper.UserMapper;
import com.example.lotterysystem.service.VerificationCodeService;
import com.example.lotterysystem.service.dto.UserLoginDTO;
import com.example.lotterysystem.service.enums.UserIdentityEnum;
import com.example.lotterysystem.service.impl.UserServiceImpl;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplSmsLoginUnitTest {

    private static final String VALID_PHONE =
            "13812345678";

    private static final String VALID_CODE =
            "1234";

    private static final Long USER_ID =
            9001L;

    @Mock
    private UserMapper userMapper;

    @Mock
    private VerificationCodeService verificationCodeService;

    @InjectMocks
    private UserServiceImpl userService;

    @BeforeAll
    static void configureJwtSecret() {
        byte[] key =
                "0123456789abcdef0123456789abcdef"
                        .getBytes(StandardCharsets.UTF_8);

        System.setProperty(
                "JWT_SECRET",
                Base64.getEncoder()
                        .encodeToString(key)
        );
    }

    @AfterAll
    static void clearJwtSecret() {
        System.clearProperty("JWT_SECRET");
    }

    @Test
    void smsLoginShouldRejectInvalidPhoneNumber() {
        ShortMessageLoginParam param =
                createLoginParam(
                        "12345",
                        VALID_CODE,
                        null
                );

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verifyNoInteractions(
                userMapper,
                verificationCodeService
        );
    }

    @Test
    void smsLoginShouldRejectMissingUser() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        VALID_CODE,
                        null
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(null);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(userMapper)
                .selectByPhoneNumber(
                        argThat(encrypt ->
                                VALID_PHONE.equals(
                                        encrypt.getValue()
                                )
                        )
                );

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void smsLoginShouldRejectMandatoryIdentityMismatch() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        VALID_CODE,
                        UserIdentityEnum.ADMIN.name()
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(user);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void smsLoginShouldRejectWrongVerificationCode() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        "9999",
                        null
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(
                createUser(
                        UserIdentityEnum.NORMAL
                )
        );

        when(
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                VALID_PHONE,
                                "9999"
                        )
        ).thenReturn(false);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(verificationCodeService)
                .verifyAndConsumeVerificationCode(
                        VALID_PHONE,
                        "9999"
                );
    }

    @Test
    void smsLoginShouldRejectExpiredVerificationCode() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        VALID_CODE,
                        null
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(
                createUser(
                        UserIdentityEnum.NORMAL
                )
        );

        when(
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                VALID_PHONE,
                                VALID_CODE
                        )
        ).thenReturn(false);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(verificationCodeService)
                .verifyAndConsumeVerificationCode(
                        VALID_PHONE,
                        VALID_CODE
                );
    }

    @Test
    void smsLoginShouldReturnJwtWhenCodeMatches() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        VALID_CODE,
                        UserIdentityEnum.NORMAL.name()
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(user);

        when(
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                VALID_PHONE,
                                VALID_CODE
                        )
        ).thenReturn(true);

        UserLoginDTO result =
                userService.login(param);

        assertNotNull(result);
        assertNotNull(result.getToken());
        assertFalse(result.getToken().isBlank());

        assertEquals(
                UserIdentityEnum.NORMAL,
                result.getIdentity()
        );

        Claims claims =
                JWTUtil.parseJWT(
                        result.getToken()
                );

        assertNotNull(claims);

        assertEquals(
                String.valueOf(USER_ID),
                String.valueOf(
                        claims.get("id")
                )
        );

        assertEquals(
                UserIdentityEnum.NORMAL.name(),
                claims.get("identity")
        );

        verify(verificationCodeService)
                .verifyAndConsumeVerificationCode(
                        VALID_PHONE,
                        VALID_CODE
                );
    }

    @Test
    void smsLoginShouldRejectNullVerificationCodeWithServiceException() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        null,
                        null
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(
                createUser(
                        UserIdentityEnum.NORMAL
                )
        );

        when(
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                VALID_PHONE,
                                null
                        )
        ).thenReturn(false);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(verificationCodeService)
                .verifyAndConsumeVerificationCode(
                        VALID_PHONE,
                        null
                );
    }

    @Test
    void smsLoginShouldSucceedWhenMandatoryIdentityIsNull() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        VALID_CODE,
                        null
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(user);

        when(
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                VALID_PHONE,
                                VALID_CODE
                        )
        ).thenReturn(true);

        UserLoginDTO result =
                userService.login(param);

        assertNotNull(result);

        assertEquals(
                UserIdentityEnum.NORMAL,
                result.getIdentity()
        );

        Claims claims =
                JWTUtil.parseJWT(
                        result.getToken()
                );

        assertNotNull(claims);

        assertEquals(
                UserIdentityEnum.NORMAL.name(),
                claims.get("identity")
        );
    }

    @Test
    void smsLoginShouldCallVerifyAndConsumeWithExactParameters() {
        ShortMessageLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        VALID_CODE,
                        null
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(user);

        when(
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                VALID_PHONE,
                                VALID_CODE
                        )
        ).thenReturn(true);

        userService.login(param);

        verify(verificationCodeService, times(1))
                .verifyAndConsumeVerificationCode(
                        VALID_PHONE,
                        VALID_CODE
                );
    }

    private ShortMessageLoginParam createLoginParam(
            String mobile,
            String code,
            String mandatoryIdentity) {

        ShortMessageLoginParam param =
                new ShortMessageLoginParam();

        param.setLoginMobile(mobile);
        param.setVerificationCode(code);
        param.setMandatoryIdentity(
                mandatoryIdentity
        );

        return param;
    }

    private UserDO createUser(
            UserIdentityEnum identity) {

        UserDO user =
                new UserDO();

        user.setId(USER_ID);
        user.setUserName("test-user");
        user.setEmail("test@example.com");
        user.setPhoneNumber(
                new Encrypt(VALID_PHONE)
        );
        user.setIdentity(
                identity.name()
        );

        return user;
    }
}