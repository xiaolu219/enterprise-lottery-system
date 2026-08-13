package com.example.lotterysystem.common.errorcode;

/**
 * @author: yibo
 */
public interface ServiceErrorCodeConstants {
    // ------ 人员模块错误码 --------

    ErrorCode REGISTER_INFO_IS_EMPTY = new ErrorCode(100, "注册信息不完整，请检查填写内容");
    ErrorCode MAIL_ERROR = new ErrorCode(101, "邮箱格式不正确，请输入有效的邮箱地址");
    ErrorCode PHONE_NUMBER_ERROR = new ErrorCode(102, "手机号格式不正确，请输入11位有效手机号");
    ErrorCode IDENTITY_ERROR = new ErrorCode(103, "用户身份选择有误，请重新选择");
    ErrorCode PASSWORD_IS_EMPTY = new ErrorCode(104, "密码不能为空，请设置您的密码");

    // 【核心修改点】根据你的正则规则给出明确提示
    // 如果你用了方案二（允许特殊字符且6-20位），用下面这行：
    ErrorCode PASSWORD_ERROR = new ErrorCode(105, "密码格式不符合要求：长度须为6-20位，可包含大小写字母、数字及特殊符号");
    // 如果你没改代码，还是原来的正则，就用这行：
    // ErrorCode PASSWORD_ERROR = new ErrorCode(105, "密码格式不符合要求：长度须为6-12位，且只能包含字母和数字");

    ErrorCode MAIL_USED = new ErrorCode(106, "该邮箱已被注册，请更换邮箱或直接登录");
    ErrorCode PHONE_NUMBER_USED = new ErrorCode(107, "该手机号已被注册，请更换手机号或直接登录");
    ErrorCode LOGIN_INFO_NOT_EXIST = new ErrorCode(108, "登录信息不存在，请检查账号和密码是否正确");
    ErrorCode LOGIN_NOT_EXIST = new ErrorCode(109, "系统不支持该登录方式");
    ErrorCode USER_INFO_IS_EMPTY = new ErrorCode(110, "该用户不存在，请先进行注册");
    ErrorCode VERIFICATION_CODE_ERROR = new ErrorCode(111, "验证码错误或已过期，请重新获取并输入");
    ErrorCode USER_NAME_USED = new ErrorCode(112, "该用户名已被注册，请更换用户名或直接登录");


    // ------ 奖品模块错误码 --------


    // ------ 活动模块错误码 --------

    ErrorCode CREATE_ACTIVITY_INFO_IS_EMPTY = new ErrorCode(300, "创建的活动信息为空，请填写活动内容");
    ErrorCode ACTIVITY_USER_ERROR = new ErrorCode(301, "活动关联的人员数据异常");
    ErrorCode ACTIVITY_PRIZE_ERROR = new ErrorCode(302, "活动关联的奖品数据异常");
    ErrorCode USER_PRIZE_AMOUNT_ERROR = new ErrorCode(303, "活动关联的奖品与人员数量设置异常");
    ErrorCode ACTIVITY_PRIZE_TIERS_ERROR = new ErrorCode(304, "活动奖品等级设置错误");
    ErrorCode ACTIVITY_STATUS_CONVERT_ERROR = new ErrorCode(305, "活动状态切换失败，请刷新后重试");
    ErrorCode CACHE_ACTIVITY_ID_IS_EMPTY = new ErrorCode(306, "缓存失败：活动ID为空");
    ErrorCode CACHE_ACTIVITY_ID_ERROR = new ErrorCode(307, "缓存失败：活动ID有误");


    // ------ 抽奖错误码 --------

    ErrorCode ACTIVITY_OR_PRIZE_IS_EMPTY = new ErrorCode(400, "抱歉，该抽奖活动或关联的奖品不存在");
    ErrorCode ACTIVITY_COMPLETED = new ErrorCode(401, "来晚啦，该抽奖活动已结束");
    ErrorCode ACTIVITY_PRIZE_COMPLETED = new ErrorCode(402, "手慢了，该奖品已被全部抽完");
    ErrorCode WINNER_PRIZE_AMOUNT_ERROR = new ErrorCode(403, "系统异常：中奖人数与奖品数量不一致");



    // ------ 图片错误码 --------

    ErrorCode PIC_UPLOAD_ERROR = new ErrorCode(500, "图片上传失败，请检查网络或图片格式后重试");

}