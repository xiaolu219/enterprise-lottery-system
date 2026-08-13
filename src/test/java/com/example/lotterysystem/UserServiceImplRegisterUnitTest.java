package com.example.lotterysystem;

import cn.hutool.crypto.digest.DigestUtil;
import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.controller.param.UserRegisterParam;
import com.example.lotterysystem.dao.dataobject.Encrypt;
import com.example.lotterysystem.dao.dataobject.UserDO;
import com.example.lotterysystem.dao.mapper.UserMapper;
import com.example.lotterysystem.service.VerificationCodeService;
import com.example.lotterysystem.service.dto.UserRegisterDTO;
import com.example.lotterysystem.service.enums.UserIdentityEnum;
import com.example.lotterysystem.service.impl.UserServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceImplRegisterUnitTest {

    private static final String VALID_NAME =
            "test-user";

    private static final String VALID_MAIL =
            "test@example.com";

    private static final String VALID_PHONE =
            "13812345678";

    private static final String VALID_PASSWORD =
            "abc12345";

    private static final Long GENERATED_USER_ID =
            9001L;

    @Mock
    private UserMapper userMapper;

    @Mock
    private VerificationCodeService verificationCodeService;

    @InjectMocks
    private UserServiceImpl userService;

    @Test
    void registerShouldRejectNullParam() {
        assertThrows(
                ServiceException.class,
                () -> userService.register(null)
        );

        verifyNoInteractions(userMapper);
    }

    @Test
    void registerShouldRejectInvalidMail() {
        UserRegisterParam param =
                createNormalParam();

        param.setMail("invalid-mail");

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verifyNoInteractions(userMapper);
    }

    @Test
    void registerShouldRejectInvalidPhoneNumber() {
        UserRegisterParam param =
                createNormalParam();

        param.setPhoneNumber("12345");

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verifyNoInteractions(userMapper);
    }

    @Test
    void registerShouldRejectUnknownIdentity() {
        UserRegisterParam param =
                createNormalParam();

        param.setIdentity("UNKNOWN");

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verifyNoInteractions(userMapper);
    }

    @Test
    void registerShouldRequirePasswordForAdmin() {
        UserRegisterParam param =
                createAdminParam();

        param.setPassword(null);

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verifyNoInteractions(userMapper);
    }

    @Test
    void registerShouldRejectPasswordContainingSpecialCharacter() {
        UserRegisterParam param =
                createAdminParam();

        param.setPassword("abc$123");

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verifyNoInteractions(userMapper);
    }

    @Test
    void registerShouldRejectUsedMailBeforeCheckingPhone() {
        UserRegisterParam param =
                createNormalParam();

        when(userMapper.countByMail(VALID_MAIL))
                .thenReturn(1);

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verify(userMapper)
                .countByMail(VALID_MAIL);

        verify(
                userMapper,
                never()
        ).countByPhone(any(Encrypt.class));

        verify(
                userMapper,
                never()
        ).countByUserName(anyString());

        verify(
                userMapper,
                never()
        ).insert(any(UserDO.class));
    }

    @Test
    void registerShouldRejectUsedPhoneNumber() {
        UserRegisterParam param =
                createNormalParam();

        when(userMapper.countByMail(VALID_MAIL))
                .thenReturn(0);

        when(userMapper.countByPhone(any(Encrypt.class)))
                .thenReturn(1);

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verify(userMapper)
                .countByMail(VALID_MAIL);

        verify(userMapper)
                .countByPhone(any(Encrypt.class));

        verify(
                userMapper,
                never()
        ).countByUserName(anyString());

        verify(
                userMapper,
                never()
        ).insert(any(UserDO.class));
    }

    @Test
    void registerShouldRejectUsedUserName() {
        UserRegisterParam param =
                createNormalParam();

        when(userMapper.countByMail(VALID_MAIL))
                .thenReturn(0);

        when(userMapper.countByPhone(any(Encrypt.class)))
                .thenReturn(0);

        when(userMapper.countByUserName(VALID_NAME))
                .thenReturn(1);

        assertThrows(
                ServiceException.class,
                () -> userService.register(param)
        );

        verify(userMapper)
                .countByMail(VALID_MAIL);

        verify(userMapper)
                .countByPhone(any(Encrypt.class));

        verify(userMapper)
                .countByUserName(VALID_NAME);

        verify(
                userMapper,
                never()
        ).insert(any(UserDO.class));
    }

    @Test
    void registerShouldAllowNormalUserWithoutPassword() {
        UserRegisterParam param =
                createNormalParam();

        stubAvailableAccountAndGeneratedId();

        UserRegisterDTO result =
                userService.register(param);

        ArgumentCaptor<UserDO> captor =
                ArgumentCaptor.forClass(UserDO.class);

        verify(userMapper)
                .insert(captor.capture());

        UserDO insertedUser =
                captor.getValue();

        assertEquals(
                GENERATED_USER_ID,
                result.getUserId()
        );

        assertEquals(
                VALID_NAME,
                insertedUser.getUserName()
        );

        assertEquals(
                VALID_MAIL,
                insertedUser.getEmail()
        );

        assertNotNull(
                insertedUser.getPhoneNumber()
        );

        assertEquals(
                VALID_PHONE,
                insertedUser
                        .getPhoneNumber()
                        .getValue()
        );

        assertEquals(
                UserIdentityEnum.NORMAL.name(),
                insertedUser.getIdentity()
        );

        assertNull(
                insertedUser.getPassword()
        );
    }

    @Test
    void registerShouldHashAdminPasswordAndReturnGeneratedId() {
        UserRegisterParam param =
                createAdminParam();

        stubAvailableAccountAndGeneratedId();

        UserRegisterDTO result =
                userService.register(param);

        ArgumentCaptor<UserDO> captor =
                ArgumentCaptor.forClass(UserDO.class);

        verify(userMapper)
                .insert(captor.capture());

        UserDO insertedUser =
                captor.getValue();

        assertEquals(
                GENERATED_USER_ID,
                result.getUserId()
        );

        assertEquals(
                UserIdentityEnum.ADMIN.name(),
                insertedUser.getIdentity()
        );

        assertEquals(
                DigestUtil.sha256Hex(VALID_PASSWORD),
                insertedUser.getPassword()
        );

        assertNotEquals(
                VALID_PASSWORD,
                insertedUser.getPassword()
        );
    }

    private void stubAvailableAccountAndGeneratedId() {
        when(userMapper.countByMail(VALID_MAIL))
                .thenReturn(0);

        when(userMapper.countByPhone(any(Encrypt.class)))
                .thenReturn(0);

        when(userMapper.countByUserName(VALID_NAME))
                .thenReturn(0);

        doAnswer(invocation -> {
            UserDO user =
                    invocation.getArgument(0);

            user.setId(GENERATED_USER_ID);

            return null;
        }).when(userMapper)
                .insert(any(UserDO.class));
    }

    private UserRegisterParam createNormalParam() {
        UserRegisterParam param =
                createBaseParam();

        param.setIdentity(
                UserIdentityEnum.NORMAL.name()
        );

        param.setPassword(null);

        return param;
    }

    private UserRegisterParam createAdminParam() {
        UserRegisterParam param =
                createBaseParam();

        param.setIdentity(
                UserIdentityEnum.ADMIN.name()
        );

        param.setPassword(
                VALID_PASSWORD
        );

        return param;
    }

    private UserRegisterParam createBaseParam() {
        UserRegisterParam param =
                new UserRegisterParam();

        param.setName(VALID_NAME);
        param.setMail(VALID_MAIL);
        param.setPhoneNumber(VALID_PHONE);

        return param;
    }
}