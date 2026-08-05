package com.example.lotterysystem;

import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.MailUtil;
import com.example.lotterysystem.common.utils.RedisUtil;
import com.example.lotterysystem.common.utils.SMSUtil;
import com.example.lotterysystem.service.impl.VerificationCodeServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
}