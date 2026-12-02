package com.zhibo.parking.service;

import com.zhibo.parking.common.AppException;
import com.zhibo.parking.common.BizException;
import com.zhibo.parking.common.ClientInfo;
import com.zhibo.parking.common.SensitiveMasker;
import com.zhibo.parking.config.AppProperties;
import com.zhibo.parking.entity.RefreshToken;
import com.zhibo.parking.entity.SysUser;
import com.zhibo.parking.mapper.RefreshTokenMapper;
import com.zhibo.parking.mapper.SysUserMapper;
import com.zhibo.parking.security.AuthContext;
import com.zhibo.parking.security.CurrentUser;
import com.zhibo.parking.security.JwtTokenProvider;
import com.zhibo.parking.security.PasswordUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SysUserMapper userMapper;
    private final RefreshTokenMapper refreshTokenMapper;
    private final JwtTokenProvider jwtTokenProvider;
    private final OpLogService opLogService;
    private final LoginLogService loginLogService;
    private final long refreshTtlDays;

    public AuthService(SysUserMapper userMapper,
                       RefreshTokenMapper refreshTokenMapper,
                       JwtTokenProvider jwtTokenProvider,
                       AppProperties appProperties,
                       OpLogService opLogService,
                       LoginLogService loginLogService) {
        this.userMapper = userMapper;
        this.refreshTokenMapper = refreshTokenMapper;
        this.jwtTokenProvider = jwtTokenProvider;
        this.opLogService = opLogService;
        this.loginLogService = loginLogService;
        this.refreshTtlDays = appProperties.getJwt().getRefreshTtlDays();
    }

    public Map<String, Object> login(String username, String password, HttpServletRequest request) {
        if (isBlank(username) || isBlank(password)) {
            throw new BizException("请输入账号和密码");
        }
        SysUser user = userMapper.findByUsername(username);
        if (user == null || !PasswordUtil.verify(password, user.getPassword())) {
            loginLogService.record(username, user == null ? null : user.getId(),
                    "fail", "fail", ClientInfo.ip(request), ClientInfo.userAgent(request), "账号或密码错误",
                    "POST", "/api/auth/login", "", SensitiveMasker.maskJson("{\"username\":\"" + username + "\"}"),
                    200, "{\"code\":1,\"msg\":\"账号或密码错误\"}", null);
            throw new BizException("账号或密码错误");
        }
        cleanupExpired();
        Map<String, Object> data = issueTokenPair(user);
        data.put("user", userView(user));
        loginLogService.record(user.getUsername(), user.getId(),
                "login", "success", ClientInfo.ip(request), ClientInfo.userAgent(request), "登录成功",
                "POST", "/api/auth/login", "", SensitiveMasker.maskJson("{\"username\":\"" + user.getUsername() + "\"}"),
                200, "{\"code\":0,\"msg\":\"ok\",\"data\":{\"user\":{\"username\":\"" + user.getUsername() + "\",\"role\":\"" + user.getRole() + "\"}}}", null);
        return data;
    }

    public Map<String, Object> refresh(String refreshToken) {
        if (isBlank(refreshToken)) {
            throw new AppException(401, "缺少刷新令牌");
        }
        RefreshToken row = refreshTokenMapper.findByToken(refreshToken);
        if (row == null) {
            throw new AppException(401, "登录已过期，请重新登录");
        }
        if (row.getExpiresAt() == null || !row.getExpiresAt().isAfter(LocalDateTime.now())) {
            refreshTokenMapper.deleteByToken(refreshToken);
            throw new AppException(401, "登录已过期，请重新登录");
        }
        SysUser user = userMapper.selectById(row.getUserId());
        if (user == null) {
            refreshTokenMapper.deleteByToken(refreshToken);
            throw new AppException(401, "登录已过期，请重新登录");
        }
        refreshTokenMapper.deleteByToken(refreshToken);
        Map<String, Object> data = issueTokenPair(user);
        data.put("user", userView(user));
        return data;
    }

    public void logout(String refreshToken, HttpServletRequest request) {
        if (isBlank(refreshToken)) {
            return;
        }
        RefreshToken row = refreshTokenMapper.findByToken(refreshToken);
        if (row != null) {
            SysUser user = userMapper.selectById(row.getUserId());
            String username = user == null ? "" : user.getUsername();
            Long userId = row.getUserId();
            refreshTokenMapper.deleteByToken(refreshToken);
            loginLogService.record(username, userId, "logout", "success",
                    ClientInfo.ip(request), ClientInfo.userAgent(request), "退出登录",
                    "POST", "/api/auth/logout", "", "{\"refreshToken\":\"******\"}",
                    200, "{\"code\":0}", null);
            return;
        }
        refreshTokenMapper.deleteByToken(refreshToken);
    }

    public Map<String, Object> me() {
        CurrentUser user = AuthContext.require();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", user.id());
        data.put("username", user.username());
        data.put("name", user.name());
        data.put("role", user.role());
        return data;
    }

    public void changePassword(String oldPassword, String newPassword) {
        CurrentUser current = AuthContext.require();
        SysUser user = userMapper.selectById(current.id());
        if (user == null || !PasswordUtil.verify(oldPassword == null ? "" : oldPassword, user.getPassword())) {
            throw new BizException("原密码错误");
        }
        if (isBlank(newPassword) || newPassword.length() < 6) {
            throw new BizException("新密码至少6位");
        }
        SysUser patch = new SysUser();
        patch.setId(user.getId());
        patch.setPassword(PasswordUtil.hash(newPassword));
        userMapper.updateById(patch);
        revokeAllForUser(user.getId());
        opLogService.log(current.username(), "修改密码", current.username());
    }

    public void revokeAllForUser(Long userId) {
        if (userId != null) {
            refreshTokenMapper.deleteByUserId(userId);
        }
    }

    private Map<String, Object> issueTokenPair(SysUser user) {
        String accessToken = jwtTokenProvider.createAccessToken(user.getId(), user.getUsername());
        String refreshToken = randomRefreshToken();
        Instant refreshExpiresAt = Instant.now().plus(refreshTtlDays, ChronoUnit.DAYS);

        RefreshToken row = new RefreshToken();
        row.setUserId(user.getId());
        row.setToken(refreshToken);
        row.setExpiresAt(LocalDateTime.ofInstant(refreshExpiresAt, ZoneId.systemDefault()));
        refreshTokenMapper.insert(row);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", accessToken);
        data.put("refreshToken", refreshToken);
        data.put("expiresIn", jwtTokenProvider.getAccessTtlSeconds());
        data.put("refreshExpiresIn", refreshTtlDays * 86400);
        data.put("refreshExpiresAt", refreshExpiresAt.toString());
        return data;
    }

    private void cleanupExpired() {
        try {
            refreshTokenMapper.deleteExpired();
        } catch (Exception ignored) {
            // 清理失败不影响主流程
        }
    }

    private static String randomRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static Map<String, Object> userView(SysUser user) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("id", user.getId());
        data.put("username", user.getUsername());
        data.put("name", user.getName());
        data.put("role", user.getRole());
        return data;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isEmpty();
    }
}
