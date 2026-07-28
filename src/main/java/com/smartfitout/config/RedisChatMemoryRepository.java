package com.smartfitout.config;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartfitout.common.constant.RedisKeyConstant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 基于 Redis 的 ChatMemoryRepository 实现
 * <p>
 * Key 格式: fitout:ai:memory:{conversationId}
 * 存储结构: JSON 数组，每个元素包含 type 和 content
 * TTL: 2 小时自动过期，避免无限增长
 * <p>
 * 替代 InMemoryChatMemoryRepository，解决重启失忆 + 多实例不共享问题
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisChatMemoryRepository implements ChatMemoryRepository {

    private static final String KEY_PREFIX = RedisKeyConstant.AI_MEMORY_KEY;
    private static final long TTL_HOURS = 2;

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public List<String> findConversationIds() {
        String pattern = KEY_PREFIX + "*";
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
            if (keys == null || keys.isEmpty()) {
                return List.of();
            }
            return keys.stream()
                    .map(k -> k.substring(KEY_PREFIX.length()))
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("查询会话ID列表失败: {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        String json = stringRedisTemplate.opsForValue().get(KEY_PREFIX + conversationId);
        if (json == null || json.isEmpty()) {
            return List.of();
        }
        try {
            List<MessageEntry> entries = objectMapper.readValue(json,
                    new TypeReference<List<MessageEntry>>() {});
            List<Message> messages = new ArrayList<>(entries.size());
            for (MessageEntry entry : entries) {
                Message msg = toMessage(entry);
                if (msg != null) {
                    messages.add(msg);
                }
            }
            return messages;
        } catch (Exception e) {
            log.warn("反序列化对话记忆失败, conversationId={}: {}", conversationId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        if (conversationId == null) return;
        try {
            List<MessageEntry> entries = messages.stream()
                    .map(this::toEntry)
                    .collect(Collectors.toList());
            String json = objectMapper.writeValueAsString(entries);
            stringRedisTemplate.opsForValue().set(
                    KEY_PREFIX + conversationId, json, TTL_HOURS, TimeUnit.HOURS);
        } catch (Exception e) {
            log.warn("保存对话记忆失败, conversationId={}: {}", conversationId, e.getMessage());
        }
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        if (conversationId == null) return;
        stringRedisTemplate.delete(KEY_PREFIX + conversationId);
    }

    // ===== 内部序列化 =====

    private Message toMessage(MessageEntry entry) {
        if (entry.content == null || entry.content.isEmpty()) return null;
        MessageType type = MessageType.valueOf(entry.type);
        return switch (type) {
            case USER -> new UserMessage(entry.content);
            case ASSISTANT -> new AssistantMessage(entry.content);
            case SYSTEM -> new SystemMessage(entry.content);
            case TOOL -> new UserMessage(entry.content); // TOOL 消息降级为 User
        };
    }

    private MessageEntry toEntry(Message message) {
        return new MessageEntry(message.getMessageType().name(), message.getText());
    }

    private static class MessageEntry {
        public String type;
        public String content;

        public MessageEntry() {}

        public MessageEntry(String type, String content) {
            this.type = type;
            this.content = content;
        }
    }
}
