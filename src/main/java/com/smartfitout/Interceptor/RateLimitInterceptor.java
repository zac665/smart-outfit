package com.smartfitout.Interceptor;

import com.smartfitout.common.util.UserContext;
import com.smartfitout.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    // 每个用户一个计数桶
    private final ConcurrentHashMap<Long, RateBucket> buckets = new ConcurrentHashMap<>();

    private static final long WINDOW_MS = 60000L;       // 时间窗口60s
    private static final long MAX_REQUESTS = 20L;       // 窗口内最多20次
    private static final long EVICT_IDLE_MS = 600000L;  // 桶空闲超过10分钟则淘汰

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return true;
        }
        RateBucket bucket = buckets.computeIfAbsent(userId, k -> new RateBucket());
        if (!bucket.tryAcquire()) {
            throw new BusinessException("请求过于频繁");
        }
        return true;
    }

    /**
     * 定时清理空闲桶，防止内存泄漏（每5分钟执行一次）
     */
    @Scheduled(fixedRate = 300000)
    public void evictIdleBuckets() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<Long, RateBucket>> it = buckets.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Long, RateBucket> entry = it.next();
            if (now - entry.getValue().getLastAccessTime() > EVICT_IDLE_MS) {
                it.remove();
            }
        }
    }

    // 固定窗口计数器：synchronized 保证窗口重置的原子性
    private static class RateBucket {
        private long windowStart = System.currentTimeMillis();
        private long count = 0;
        private volatile long lastAccessTime = System.currentTimeMillis();

        synchronized boolean tryAcquire() {
            long now = System.currentTimeMillis();
            lastAccessTime = now;
            if (now - windowStart > WINDOW_MS) {
                windowStart = now;
                count = 0;
            }
            return ++count <= MAX_REQUESTS;
        }

        long getLastAccessTime() {
            return lastAccessTime;
        }
    }
}
