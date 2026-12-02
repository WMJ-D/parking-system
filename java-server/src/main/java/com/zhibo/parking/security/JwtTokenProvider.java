package com.zhibo.parking.security;

import com.zhibo.parking.common.AppException;
import com.zhibo.parking.config.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final long accessTtlSeconds;

    public JwtTokenProvider(AppProperties appProperties) {
        String secret = appProperties.getJwt().getSecret();
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("app.jwt.secret 至少需要 32 个字符");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.accessTtlSeconds = appProperties.getJwt().getAccessTtlSeconds();
    }

    public long getAccessTtlSeconds() {
        return accessTtlSeconds;
    }

    public String createAccessToken(long userId, String username) {
        Instant now = Instant.now();
        return Jwts.builder()
                .claim("id", userId)
                .claim("username", username)
                .claim("type", "access")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(accessTtlSeconds)))
                .signWith(key)
                .compact();
    }

    public AccessPayload parseAccess(String token) {
        Claims claims;
        try {
            claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
        } catch (ExpiredJwtException error) {
            throw new AppException(401, "登录已过期");
        } catch (Exception error) {
            throw new AppException(401, "登录状态无效");
        }
        if (!"access".equals(String.valueOf(claims.get("type")))) {
            throw new AppException(401, "令牌类型错误");
        }
        Object idClaim = claims.get("id");
        long userId;
        try {
            userId = Long.parseLong(String.valueOf(idClaim));
        } catch (NumberFormatException error) {
            throw new AppException(401, "登录状态无效");
        }
        return new AccessPayload(userId, String.valueOf(claims.get("username")));
    }

    public record AccessPayload(long id, String username) {
    }
}
