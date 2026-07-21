package com.smartfitout.Interceptor;

import com.smartfitout.common.util.UserContext;
import com.smartfitout.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    //每个用户一个计数桶
    private final ConcurrentHashMap<Long, RateBucket> buckets=new ConcurrentHashMap<>();

    private static final long WINDOW_MS=60000L;//时间窗口60s
    private static final long MAX_REQUESTS=20L;//窗口内最多20次

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Long userId= UserContext.getUserId();
        if(userId==null){
            return true;
        }
        RateBucket bucket=buckets.computeIfAbsent(userId,k->new RateBucket());
        if(!bucket.tryAcquire()){
            throw new BusinessException("请求过于频繁");
        }
        return true;
    }

    // 固定窗口计数器：窗口内累加，超过窗口就重置
    private static class RateBucket {
        private final AtomicLong windowStart = new AtomicLong(System.currentTimeMillis());
        private final AtomicLong count = new AtomicLong(0);

        boolean tryAcquire() {
            long now = System.currentTimeMillis();
            if (now - windowStart.get() > WINDOW_MS) {
                windowStart.set(now);   // 窗口过期，重新开始计数
                count.set(0);
            }
            return count.incrementAndGet() <= MAX_REQUESTS;
        }
    }
}
