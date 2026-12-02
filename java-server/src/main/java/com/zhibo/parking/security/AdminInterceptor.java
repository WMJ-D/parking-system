package com.zhibo.parking.security;

import com.zhibo.parking.common.AppException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class AdminInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        if (method.getMethodAnnotation(RequireAdmin.class) == null) {
            return true;
        }
        CurrentUser user = AuthContext.require();
        if (!user.isAdmin()) {
            throw new AppException(403, "需要管理员权限");
        }
        return true;
    }
}
