package com.example.lotterysystem.common.interceptor;

import com.example.lotterysystem.common.utils.JWTUtil;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录认证拦截器。
 * <p>
 * 校验 user_token header 中的 JWT，并将当前用户信息写入 request attribute。
 */
@Slf4j
@Component
public class LoginInterceptor implements HandlerInterceptor {

    public static final String CURRENT_USER_ID = "currentUserId";
    public static final String CURRENT_USER_IDENTITY = "currentUserIdentity";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String token = request.getHeader("user_token");

        log.info("获取路径：{}", request.getRequestURI());

        Claims claims = JWTUtil.parseJWT(token);
        if (null == claims) {
            log.error("解析JWT令牌失败！");
            response.setStatus(401);
            return false;
        }

        // 提取认证上下文，写入 request，供后续拦截器/Controller 使用
        Object idObj = claims.get("id");
        if (idObj instanceof Number number) {
            request.setAttribute(CURRENT_USER_ID, number.longValue());
        }

        Object identityObj = claims.get("identity");
        if (identityObj instanceof String identity) {
            request.setAttribute(CURRENT_USER_IDENTITY, identity);
        }

        log.info("解析JWT令牌成功！放行");
        return true;
    }
}
