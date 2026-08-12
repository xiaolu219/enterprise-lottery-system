package com.example.lotterysystem.common.interceptor;

import com.example.lotterysystem.service.enums.UserIdentityEnum;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * ADMIN 授权拦截器。
 * <p>
 * 职责：检查已由 LoginInterceptor 写入 request 的当前用户身份，
 * 仅放行 ADMIN 用户。
 * <p>
 * 此拦截器不解析 JWT、不读取 user_token header、不查询数据库。
 */
@Slf4j
@Component
public class AdminInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request,
                             HttpServletResponse response,
                             Object handler) {
        Object identityObj = request.getAttribute(
                LoginInterceptor.CURRENT_USER_IDENTITY);

        if (!(identityObj instanceof String identity)) {
            log.warn("AdminInterceptor: 未找到认证身份信息，拒绝访问");
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }

        UserIdentityEnum userIdentity = UserIdentityEnum.forName(identity);
        if (userIdentity != UserIdentityEnum.ADMIN) {
            log.warn("AdminInterceptor: 非 ADMIN 用户尝试访问管理接口, identity={}", identity);
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return false;
        }

        log.info("AdminInterceptor: ADMIN 用户放行");
        return true;
    }
}
