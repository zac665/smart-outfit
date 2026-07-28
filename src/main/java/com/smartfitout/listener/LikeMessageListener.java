package com.smartfitout.listener;

import com.smartfitout.config.RabbitConfig;
import com.smartfitout.pojo.dto.LikeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.mapper.ContentMapper;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/**
 * 点赞消息监听器，异步处理点赞/取消点赞的DB更新
 */
@Slf4j
@Component
public class LikeMessageListener {

    @Autowired
    private ContentMapper contentMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @RabbitListener(queues = RabbitConfig.CONTENT_LIKE_QUEUE)
    public void handleLikeMessage(LikeMessage message) {
        Long contentId = message.getContentId();
        Integer likeChange = message.getLikeChange();
        log.info("收到点赞MQ消息: contentId={}, likeChange={}", contentId, likeChange);

        // 原子SQL更新点赞数，避免并发读-改-写丢失更新,乐观锁
        int affected = contentMapper.atomicUpdateLikes(contentId, likeChange);
        if (affected == 0) {
            log.warn("点赞消息处理失败，内容不存在: contentId={}", contentId);
            return;
        }

        // 清除内容列表缓存
        evictContentCache();
        stringRedisTemplate.delete(RedisKeyConstant.CONTENT_INFO_KEY + contentId);
        log.info("点赞DB更新完成: contentId={}, likeChange={}", contentId, likeChange);
    }

    private void evictContentCache() {
        String pattern = RedisKeyConstant.CONTENT_INFO_KEY + "*";
        try {
            Set<String> keys = stringRedisTemplate.execute((RedisCallback<Set<String>>) connection -> {
                Set<String> result = new HashSet<>();
                ScanOptions options = ScanOptions.scanOptions().match(pattern).count(100).build();
                try (Cursor<byte[]> cursor = connection.scan(options)) {
                    while (cursor.hasNext()) {
                        result.add(new String(cursor.next(), StandardCharsets.UTF_8));
                    }
                }
                return result;
            });
            if (keys != null && !keys.isEmpty()) {
                stringRedisTemplate.delete(keys);
            }
        } catch (Exception e) {
            log.warn("内容缓存清除失败（忽略）: {}", e.getMessage());
        }
    }
}
