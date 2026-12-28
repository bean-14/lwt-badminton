package edu.scau.mis.lwt.common.utils;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JwtUtils 最小单元测试（不依赖 Spring 容器 / 数据库）。
 */
class JwtUtilsTest {

    private static final String SECRET = "unit-test-secret-key-at-least-32-bytes-long-2026";

    @Test
    void generateAndParseToken() {
        JwtUtils jwtUtils = new JwtUtils(SECRET, 86_400_000L);
        String token = jwtUtils.generateToken(7L, "tester", "coach");

        assertEquals(7L, jwtUtils.getUserId(token));
        assertEquals("tester", jwtUtils.getUsername(token));
        assertEquals("coach", jwtUtils.getUserType(token));
        assertFalse(jwtUtils.isTokenExpired(token));

        Claims claims = jwtUtils.parseToken(token);
        assertEquals(86_400L, claims.getExpiration().getTime() / 1000 - claims.getIssuedAt().getTime() / 1000);
    }

    @Test
    void expiredTokenIsDetected() {
        JwtUtils jwtUtils = new JwtUtils(SECRET, -1_000L);
        String token = jwtUtils.generateToken(1L, "expired", "student");
        // jjwt 在解析过期 token 时抛出 ExpiredJwtException（JwtInterceptor 据此返回 1004）
        assertThrows(Exception.class, () -> jwtUtils.parseToken(token));
    }

    @Test
    void shortSecretIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new JwtUtils("too-short", 1000L));
    }

    @Test
    void tamperedTokenIsRejected() {
        JwtUtils jwtUtils = new JwtUtils(SECRET, 60_000L);
        String token = jwtUtils.generateToken(1L, "a", "student");
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThrows(Exception.class, () -> jwtUtils.parseToken(tampered));
    }
}
