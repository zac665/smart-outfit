package com.smartfitout.Interceptor;

import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.util.JwtUtil;
import com.smartfitout.common.util.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class JwtInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final StringRedisTemplate stringRedisTemplate;
    public JwtInterceptor(JwtUtil jwtUtil, StringRedisTemplate stringRedisTemplate) {
        this.jwtUtil = jwtUtil;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String token = request.getHeader("Authorization");
        // 去除 "Bearer " 前缀，前端发送格式为 "Bearer <jwt>"
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        if (token == null || !jwtUtil.validateToken(token)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);//401
            return false;
        }
        //校验类型
        if(!"access".equals(jwtUtil.getTokenType(token))){
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);//401
            return false;
        }
        // 校验黑名单：登出后的 token 会被加入 Redis 黑名单
        String blacklistKey = RedisKeyConstant.ACCESS_TOKEN_BLACKLIST + token;
        if (stringRedisTemplate.hasKey(blacklistKey)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);//401
            return false;
        }
        UserContext.setUserId(jwtUtil.getUserId(token));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        UserContext.removeUserId();
    }
}
