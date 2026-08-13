package com.example.lotterysystem;

import cn.hutool.crypto.digest.DigestUtil;
import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.JWTUtil;
import com.example.lotterysystem.controller.param.UserLoginParam;
import com.example.lotterysystem.controller.param.UserPasswordLoginParam;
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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplPasswordLoginUnitTest {

    private static final String VALID_USERNAME =
            "test-user";

    private static final String VALID_MAIL =
            "test@example.com";

    private static final String VALID_PHONE =
            "13812345678";

    private static final String VALID_PASSWORD =
            "abc12345";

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
    void loginShouldRejectUnsupportedLoginParamType() {
        UserLoginParam param =
                new UserLoginParam();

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
    void passwordLoginShouldRejectWhenUserNameNotFound() {
        UserPasswordLoginParam param =
                createLoginParam(
                        "non-existent-user",
                        VALID_PASSWORD,
                        null
                );

        when(userMapper.selectByUserName("non-existent-user"))
                .thenReturn(null);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(userMapper)
                .selectByUserName("non-existent-user");

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void passwordLoginShouldRejectMissingUser() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_MAIL,
                        VALID_PASSWORD,
                        null
                );

        when(userMapper.selectByMail(VALID_MAIL))
                .thenReturn(null);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(userMapper)
                .selectByMail(VALID_MAIL);

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void passwordLoginShouldRejectMandatoryIdentityMismatch() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_MAIL,
                        VALID_PASSWORD,
                        UserIdentityEnum.ADMIN.name()
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL,
                        VALID_PASSWORD
                );

        when(userMapper.selectByMail(VALID_MAIL))
                .thenReturn(user);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(userMapper)
                .selectByMail(VALID_MAIL);

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void passwordLoginShouldRejectWrongPassword() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_MAIL,
                        "wrong123",
                        null
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL,
                        VALID_PASSWORD
                );

        when(userMapper.selectByMail(VALID_MAIL))
                .thenReturn(user);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(userMapper)
                .selectByMail(VALID_MAIL);

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void passwordLoginShouldLoginByMailAndReturnJwt() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_MAIL,
                        VALID_PASSWORD,
                        UserIdentityEnum.NORMAL.name()
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL,
                        VALID_PASSWORD
                );

        when(userMapper.selectByMail(VALID_MAIL))
                .thenReturn(user);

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
                JWTUtil.parseJWT(result.getToken());

        assertNotNull(claims);

        assertEquals(
                String.valueOf(USER_ID),
                String.valueOf(claims.get("id"))
        );

        assertEquals(
                UserIdentityEnum.NORMAL.name(),
                claims.get("identity")
        );

        verify(userMapper)
                .selectByMail(VALID_MAIL);

        verify(
                userMapper,
                never()
        ).selectByPhoneNumber(any(Encrypt.class));

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void passwordLoginShouldLoginByPhoneNumberAndReturnJwt() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_PHONE,
                        VALID_PASSWORD,
                        null
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.ADMIN,
                        VALID_PASSWORD
                );

        when(
                userMapper.selectByPhoneNumber(
                        any(Encrypt.class)
                )
        ).thenReturn(user);

        UserLoginDTO result =
                userService.login(param);

        assertNotNull(result);
        assertNotNull(result.getToken());
        assertFalse(result.getToken().isBlank());

        assertEquals(
                UserIdentityEnum.ADMIN,
                result.getIdentity()
        );

        Claims claims =
                JWTUtil.parseJWT(result.getToken());

        assertNotNull(claims);

        assertEquals(
                String.valueOf(USER_ID),
                String.valueOf(claims.get("id"))
        );

        assertEquals(
                UserIdentityEnum.ADMIN.name(),
                claims.get("identity")
        );

        verify(
                userMapper,
                never()
        ).selectByMail(anyString());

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
    void passwordLoginShouldLoginByUserNameAndReturnJwt() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_USERNAME,
                        VALID_PASSWORD,
                        UserIdentityEnum.NORMAL.name()
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL,
                        VALID_PASSWORD
                );

        when(userMapper.selectByUserName(VALID_USERNAME))
                .thenReturn(user);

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
                JWTUtil.parseJWT(result.getToken());

        assertNotNull(claims);

        assertEquals(
                String.valueOf(USER_ID),
                String.valueOf(claims.get("id"))
        );

        assertEquals(
                UserIdentityEnum.NORMAL.name(),
                claims.get("identity")
        );

        verify(userMapper)
                .selectByUserName(VALID_USERNAME);

        verify(
                userMapper,
                never()
        ).selectByMail(anyString());

        verify(
                userMapper,
                never()
        ).selectByPhoneNumber(any(Encrypt.class));

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void passwordLoginShouldRejectWrongPasswordByUserName() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_USERNAME,
                        "wrong123",
                        null
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL,
                        VALID_PASSWORD
                );

        when(userMapper.selectByUserName(VALID_USERNAME))
                .thenReturn(user);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(userMapper)
                .selectByUserName(VALID_USERNAME);

        verifyNoInteractions(
                verificationCodeService
        );
    }

    @Test
    void passwordLoginShouldRejectMandatoryIdentityMismatchByUserName() {
        UserPasswordLoginParam param =
                createLoginParam(
                        VALID_USERNAME,
                        VALID_PASSWORD,
                        UserIdentityEnum.ADMIN.name()
                );

        UserDO user =
                createUser(
                        UserIdentityEnum.NORMAL,
                        VALID_PASSWORD
                );

        when(userMapper.selectByUserName(VALID_USERNAME))
                .thenReturn(user);

        assertThrows(
                ServiceException.class,
                () -> userService.login(param)
        );

        verify(userMapper)
                .selectByUserName(VALID_USERNAME);

        verifyNoInteractions(
                verificationCodeService
        );
    }

    private UserPasswordLoginParam createLoginParam(
            String loginName,
            String password,
            String mandatoryIdentity) {

        UserPasswordLoginParam param =
                new UserPasswordLoginParam();

        param.setLoginName(loginName);
        param.setPassword(password);
        param.setMandatoryIdentity(
                mandatoryIdentity
        );

        return param;
    }

    private UserDO createUser(
            UserIdentityEnum identity,
            String rawPassword) {

        UserDO user = new UserDO();

        user.setId(USER_ID);
        user.setUserName("test-user");
        user.setEmail(VALID_MAIL);
        user.setPhoneNumber(
                new Encrypt(VALID_PHONE)
        );
        user.setIdentity(identity.name());
        user.setPassword(
                DigestUtil.sha256Hex(rawPassword)
        );

        return user;
    }
}