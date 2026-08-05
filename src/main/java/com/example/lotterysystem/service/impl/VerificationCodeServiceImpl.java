package com.example.lotterysystem.service.impl;

import com.example.lotterysystem.common.errorcode.ServiceErrorCodeConstants;
import com.example.lotterysystem.common.exception.ServiceException;
import com.example.lotterysystem.common.utils.*;
import com.example.lotterysystem.service.VerificationCodeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * @author: yibo
 */
@Service
public class VerificationCodeServiceImpl implements VerificationCodeService {

    private static final Logger logger = LoggerFactory.getLogger(VerificationCodeServiceImpl.class);

    // Redis key前缀
    private static final String VERIFICATION_CODE_PREFIX = "VERIFICATION_CODE_";
    private static final Long VERIFICATION_CODE_TIMEOUT = 60L;

    @Autowired
    private SMSUtil smsUtil;
    @Autowired
    private RedisUtil redisUtil;
    @Autowired
    private MailUtil mailUtil;  // 注入邮件工具类

    @Override
    public void sendVerificationCode(String phoneNumber) {
        // 校验手机号
        if (!RegexUtil.checkMobile(phoneNumber)) {
            throw new ServiceException(ServiceErrorCodeConstants.PHONE_NUMBER_ERROR);
        }

        // 生成随机验证码
        String code = CaptchaUtil.getCaptcha(4);

        // 1. 控制台输出（保留，方便服务器日志查看）
        logger.info("========== 验证码发送 ==========");
        logger.info("开始处理验证码发送请求");
        logger.info("有效期：{}秒", VERIFICATION_CODE_TIMEOUT);
        logger.info("================================");

        // 2. 发送验证码邮件
        try {

            // 新代码：标题只显示“抽奖系统验证码+手机号”
            String emailContent = buildEmailContent(phoneNumber, code);
            String emailSubject = "抽奖系统验证码" + phoneNumber;

            boolean sendSuccess = mailUtil.sendHtmlMail(
                    "2195188215@qq.com",  // 你的QQ邮箱
                    emailSubject,
                    emailContent
            );

            if (sendSuccess) {
                logger.info("验证码邮件发送成功");
            } else {
                logger.warn("验证码邮件发送失败");
            }
        } catch (Exception e) {
            logger.error("发送验证码邮件时发生异常", e);
            // 邮件发送失败不影响主流程，继续执行
        }

        // 3. 缓存验证码到Redis
        redisUtil.set(VERIFICATION_CODE_PREFIX + phoneNumber, code, VERIFICATION_CODE_TIMEOUT);
    }

    /**
     * 构建邮件内容（简洁版，一眼看到验证码）
     */
    private String buildEmailContent(String phoneNumber, String code) {
        StringBuilder sb = new StringBuilder();
        sb.append("<div style='font-family: Microsoft YaHei, sans-serif; padding: 20px; max-width: 400px;'>");

        // 大标题
        sb.append("<h2 style='color: #e74c3c; margin: 0 0 20px 0;'>🎲 抽奖系统验证码</h2>");

        // 验证码大字体显示（核心信息）
        sb.append("<div style='background: #fff3f3; border: 2px solid #e74c3c; border-radius: 8px; padding: 20px; text-align: center; margin: 15px 0;'>");
        sb.append("<p style='margin: 0 0 10px 0; color: #666; font-size: 14px;'>您的验证码</p>");
        sb.append("<p style='margin: 0; font-size: 48px; color: #e74c3c; font-weight: bold; letter-spacing: 10px;'>").append(code).append("</p>");
        sb.append("</div>");

        // 辅助信息
        sb.append("<p style='color: #666; font-size: 14px; margin: 10px 0;'>手机号：<strong>").append(phoneNumber).append("</strong></p>");
        sb.append("<p style='color: #999; font-size: 13px; margin: 5px 0;'>⏱️ 有效期 ").append(VERIFICATION_CODE_TIMEOUT).append(" 秒</p>");

        // 分隔线
        sb.append("<hr style='border: none; border-top: 1px solid #eee; margin: 20px 0;'>");

        // 底部提示
        sb.append("<p style='color: #bbb; font-size: 12px; margin: 0;'>此邮件由抽奖系统自动发送，请勿回复</p>");
        sb.append("</div>");

        return sb.toString();
    }

    @Override
    public String getVerificationCode(String phoneNumber) {
        // 校验手机号
        if (!RegexUtil.checkMobile(phoneNumber)) {
            throw new ServiceException(ServiceErrorCodeConstants.PHONE_NUMBER_ERROR);
        }

        return redisUtil.get(VERIFICATION_CODE_PREFIX + phoneNumber);
    }

    @Override
    public boolean verifyAndConsumeVerificationCode(
            String phoneNumber,
            String verificationCode) {

        if (!RegexUtil.checkMobile(phoneNumber)) {
            throw new ServiceException(
                    ServiceErrorCodeConstants.PHONE_NUMBER_ERROR
            );
        }

        if (!org.springframework.util.StringUtils.hasText(
                verificationCode)) {
            return false;
        }

        return redisUtil.compareAndDelete(
                VERIFICATION_CODE_PREFIX + phoneNumber,
                verificationCode
        );
    }
}
