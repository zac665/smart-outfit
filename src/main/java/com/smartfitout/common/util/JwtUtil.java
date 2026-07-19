package com.smartfitout.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.access-expiration}")
    private long accessExpiration;

    //获取刷新令牌的过期时间（毫秒）
    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    public long getRefreshExpiration() {
        return refreshExpiration;
    }

    @Value("${jwt.refresh_threshold}")
    private long refreshThreshold;

    //生成密钥
    private SecretKey getKey(){
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    //生成token
    public String generateAccessToken(Long userId,String phone,String role){
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("role", role)
                .claim("phone", phone)
                .claim("type","access")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + accessExpiration))
                .signWith(getKey())
                .compact();//序列化为字符串
    }

    public String generateRefreshToken(Long userId){
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .claim("type","refresh")
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + refreshExpiration))
                .signWith(getKey())
                .compact();//序列化为字符串
    }
    //解析token
    public Claims parseToken(String token){
        return Jwts.parser()
                .verifyWith(getKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();//Base64Url 解码 Payload，反序列化为 Claims 对象
    }

    //从token中获取用户id
    public Long getUserId(String token){
        return Long.parseLong(parseToken(token).getSubject());
    }
    //从token中获取用户角色
    public String getRole(String token){
        return parseToken(token).get("role", String.class);
    }
    //从token中获取token类型
    public String getTokenType(String token){
        return parseToken(token).get("type", String.class);
    }

    //校验 Token 是否有效
    public boolean validateToken(String token) {
        try {
            parseToken(token);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
    //判断 Token 是否即将过期
    public boolean isTokenExpiringSoon(String token) {
        try {
            Claims claims = parseToken(token);
            // 获取 token 的剩余时间
            long remaining=claims.getExpiration().getTime()-System.currentTimeMillis();
            // 判断 token 是否在刷新阈值内，即是否即将过期
            return remaining >0&&remaining<refreshThreshold;
        } catch (Exception e) {
            return false;
        }
    }
    //获取 token 剩余有效期（毫秒）
    public long getRemainingTime(String token) {
        try {
            Claims claims = parseToken(token);
            return claims.getExpiration().getTime() - System.currentTimeMillis();
        } catch (Exception e) {
            return 0;
        }
    }
}
