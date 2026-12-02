package com.zhibo.parking.security;

import com.zhibo.parking.common.AppException;
import com.zhibo.parking.common.JacksonHolder;
import com.zhibo.parking.entity.SysUser;
import com.zhibo.parking.mapper.SysUserMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

@Component
@Order(100)
public class AuthenticationFilter extends OncePerRequestFilter {

    private static final Set<String> PUBLIC_EXACT = Set.of(
            "/api/auth/login",
            "/api/auth/refresh",
            "/api/auth/logout");

    private final JwtTokenProvider jwtTokenProvider;
    private final SysUserMapper userMapper;

    public AuthenticationFilter(JwtTokenProvider jwtTokenProvider, SysUserMapper userMapper) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.userMapper = userMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (!path.startsWith("/api/")) {
            return true;
        }
        return PUBLIC_EXACT.contains(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            AuthContext.set(authenticate(request));
            chain.doFilter(request, response);
        } catch (AppException error) {
            writeError(response, error);
        } finally {
            AuthContext.clear();
        }
    }

    private CurrentUser authenticate(HttpServletRequest request) {
        String token = resolveToken(request);
        if (token == null || token.isBlank()) {
            throw new AppException(401, "未登录");
        }
        JwtTokenProvider.AccessPayload payload = jwtTokenProvider.parseAccess(token);
        SysUser user = userMapper.selectById(payload.id());
        if (user == null) {
            throw new AppException(401, "用户不存在");
        }
        return new CurrentUser(user.getId(), user.getUsername(), user.getName(), user.getRole());
    }

    private String resolveToken(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith("Bearer ")) {
            return authorization.substring(7);
        }
        String queryToken = request.getParameter("token");
        return (queryToken == null || queryToken.isBlank()) ? null : queryToken;
    }

    private void writeError(HttpServletResponse response, AppException error) throws IOException {
        if (response.isCommitted()) {
            return;
        }
        response.setStatus(error.getStatus());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("code", error.getCode());
        payload.put("msg", error.getMessage());
        if (error.getStatus() == 401 && error.getMessage() != null && error.getMessage().contains("过期")) {
            payload.put("expired", true);
        }
        response.getWriter().write(JacksonHolder.toJson(payload));
    }
}
