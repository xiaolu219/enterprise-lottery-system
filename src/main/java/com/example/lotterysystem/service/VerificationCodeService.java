package com.example.lotterysystem.service;

/**
 * @author: yibo
 */
public interface VerificationCodeService {

    /**
     * 发送验证码
     *
     * @param phoneNumber
     */
    void sendVerificationCode(String phoneNumber);

    /**
     * 从缓存中获取验证码
     *
     * @param phoneNumber
     * @return
     */
    String getVerificationCode(String phoneNumber);

    /**
     * 原子校验并消费验证码。
     *
     * @param phoneNumber     手机号
     * @param verificationCode 用户提交的验证码
     * @return 验证成功并删除缓存时返回 true
     */
    boolean verifyAndConsumeVerificationCode(
            String phoneNumber,
            String verificationCode);

}
