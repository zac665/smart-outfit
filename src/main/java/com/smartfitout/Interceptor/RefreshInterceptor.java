package com.smartfitout.Interceptor;

import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.util.JwtUtil;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.entity.User;
import com.smartfitout.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RefreshInterceptor implements HandlerInterceptor {

    private JwtUtil jwtUtil;
    private UserService userService;
    private StringRedisTemplate stringRedisTemplate;

    public RefreshInterceptor(JwtUtil jwtUtil, UserService userService, StringRedisTemplate stringRedisTemplate) {
        this.jwtUtil = jwtUtil;
        this.userService = userService;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String token = request.getHeader("Authorization");
        // 去除 "Bearer " 前缀
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        if (token != null && jwtUtil.validateToken(token) && jwtUtil.isTokenExpiringSoon(token)) {
            Long userId = UserContext.getUserId();
            if (userId == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return false;
            }
            User user = userService.query().eq("id", userId).one();
            if (user == null) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return false;
            }
            String accessToken = jwtUtil.generateAccessToken(userId, user.getPhone(), user.getRole());
            response.setHeader("X-New-Token", accessToken);
            // 同时存入 request attribute，供 SSE 流式接口读取
            request.setAttribute("X-New-Token", accessToken);
        }
        return true;
    }
}
