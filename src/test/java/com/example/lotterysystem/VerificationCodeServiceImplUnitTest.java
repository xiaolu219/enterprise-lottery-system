package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.MailUtil;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.common.utils.SMSUtil;
import com.example.lotterysystem.service.impl.VerificationCodeServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VerificationCodeServiceImplUnitTest {

    private static final String PHONE =
            "13812345678";

    private static final String CODE =
            "1234";

    private static final String REDIS_KEY =
            "VERIFICATION_CODE_" + PHONE;

    @Mock
    private SMSUtil smsUtil;

    @Mock
    private RedisUtil redisUtil;

    @Mock
    private MailUtil mailUtil;

    @InjectMocks
    private VerificationCodeServiceImpl verificationCodeService;

    // ─────────────────────────────────────────
    // verifyAndConsumeVerificationCode tests
    // ─────────────────────────────────────────

    @Test
    void verifyAndConsumeShouldRejectInvalidPhoneNumber() {
        assertThrows(
                ServiceException.class,
                () -> verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                "12345",
                                CODE
                        )
        );

        verifyNoInteractions(redisUtil);
    }

    @Test
    void verifyAndConsumeShouldReturnFalseForNullCode() {
        boolean result =
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                PHONE,
                                null
                        );

        assertFalse(result);
        verifyNoInteractions(redisUtil);
    }

    @Test
    void verifyAndConsumeShouldReturnFalseForBlankCode() {
        boolean result =
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                PHONE,
                                "   "
                        );

        assertFalse(result);
        verifyNoInteractions(redisUtil);
    }

    @Test
    void verifyAndConsumeShouldReturnTrueWhenRedisConsumesCode() {
        when(
                redisUtil.compareAndDelete(
                        REDIS_KEY,
                        CODE
                )
        ).thenReturn(true);

        boolean result =
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                PHONE,
                                CODE
                        );

        assertTrue(result);

        verify(redisUtil)
                .compareAndDelete(
                        REDIS_KEY,
                        CODE
                );
    }

    @Test
    void verifyAndConsumeShouldReturnFalseWhenCodeDoesNotMatch() {
        when(
                redisUtil.compareAndDelete(
                        REDIS_KEY,
                        CODE
                )
        ).thenReturn(false);

        boolean result =
                verificationCodeService
                        .verifyAndConsumeVerificationCode(
                                PHONE,
                                CODE
                        );

        assertFalse(result);

        verify(redisUtil)
                .compareAndDelete(
                        REDIS_KEY,
                        CODE
                );
    }

    // ─────────────────────────────────────────
    // sendVerificationCode tests
    // ─────────────────────────────────────────

    @Test
    void sendVerificationCodeShouldRejectInvalidPhoneNumber() {
        assertThrows(
                ServiceException.class,
                () -> verificationCodeService
                        .sendVerificationCode("999")
        );

        verifyNoInteractions(mailUtil, redisUtil);
    }

    @Test
    void sendVerificationCodeShouldStoreGeneratedCodeWithExpectedKeyAndTtl() {
        verificationCodeService
                .sendVerificationCode(PHONE);

        ArgumentCaptor<String> keyCaptor =
                ArgumentCaptor.forClass(String.class);

        ArgumentCaptor<String> codeCaptor =
                ArgumentCaptor.forClass(String.class);

        ArgumentCaptor<Long> ttlCaptor =
                ArgumentCaptor.forClass(Long.class);

        verify(redisUtil)
                .set(
                        keyCaptor.capture(),
                        codeCaptor.capture(),
                        ttlCaptor.capture()
                );

        assertEquals(
                "VERIFICATION_CODE_" + PHONE,
                keyCaptor.getValue()
        );

        String capturedCode = codeCaptor.getValue();

        assertEquals(4, capturedCode.length());

        assertTrue(
                capturedCode.chars()
                        .allMatch(Character::isDigit),
                "验证码应全为数字"
        );

        assertEquals(
                60L,
                ttlCaptor.getValue()
        );
    }

    @Test
    void sendVerificationCodeShouldInvokeMailWithExpectedMetadata() {
        verificationCodeService
                .sendVerificationCode(PHONE);

        ArgumentCaptor<String> toCaptor =
                ArgumentCaptor.forClass(String.class);

        ArgumentCaptor<String> subjectCaptor =
                ArgumentCaptor.forClass(String.class);

        ArgumentCaptor<String> contentCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(mailUtil, times(1))
                .sendHtmlMail(
                        toCaptor.capture(),
                        subjectCaptor.capture(),
                        contentCaptor.capture()
                );

        // Characterisation: current hardcoded recipient
        assertEquals(
                "2195188215@qq.com",
                toCaptor.getValue()
        );

        String subject = subjectCaptor.getValue();

        assertTrue(
                subject.contains("抽奖系统验证码"),
                "标题应包含'抽奖系统验证码'"
        );

        assertTrue(
                subject.contains(PHONE),
                "标题应包含手机号"
        );

        // Verify the same code was passed to both mail and Redis
        ArgumentCaptor<String> redisCodeCaptor =
                ArgumentCaptor.forClass(String.class);

        verify(redisUtil)
                .set(
                        anyString(),
                        redisCodeCaptor.capture(),
                        anyLong()
                );

        String redisCode = redisCodeCaptor.getValue();

        assertTrue(
                contentCaptor.getValue().contains(redisCode),
                "邮件正文应包含与Redis中相同的验证码"
        );
    }

    @Test
    void sendVerificationCodeShouldStillStoreCodeWhenMailThrowsException() {
        when(mailUtil.sendHtmlMail(
                anyString(),
                anyString(),
                anyString()
        )).thenThrow(new RuntimeException("SMTP error"));

        // Characterization: 邮件异常被吞掉，不向外抛
        assertDoesNotThrow(
                () -> verificationCodeService
                        .sendVerificationCode(PHONE)
        );

        // Redis 仍被写入
        verify(redisUtil, times(1))
                .set(
                        eq("VERIFICATION_CODE_" + PHONE),
                        anyString(),
                        eq(60L)
                );
    }
}