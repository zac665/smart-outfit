package com.smartfitout.AiService.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smartfitout.AiService.AiChatService;
import com.smartfitout.common.util.AiUtil;
import com.smartfitout.mapper.AiChatHistoryMapper;
import com.smartfitout.mapper.ClothesMapper;
import com.smartfitout.mapper.UserMapper;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI 对话服务实现
 * - 使用 Spring AI ChatClient 调用通义千问
 * - 每个用户独立的对话记忆窗口（避免多用户记忆串台）
 * - RAG：useRag=true 注入用户全部衣柜；clothesIds 非空则仅注入选中的衣物
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatServiceImpl implements AiChatService {

    private final ChatClient chatClient;
    private final AiUtil aiUtil;
    private final ClothesMapper clothesMapper;
    private final UserMapper userMapper;
    private final AiChatHistoryMapper aiChatHistoryMapper;

    @Value("${spring.ai.dashscope.chat.options.model:unknown}")
    private String modelName;

    /** 每个用户独立的对话记忆窗口（内存实现，窗口 20 条） */
    private Map<Long, ChatMemory> memoryCache = new ConcurrentHashMap<>();

    private ChatMemory getMemory(Long userId) {
        return memoryCache.computeIfAbsent(userId,
                id -> MessageWindowChatMemory.builder().maxMessages(20).build());
    }

    /** 获取 RAG 上下文（用户身材 + 衣柜） */
    private String buildRagContext(Long userId, boolean useRag, List<Long> clothesIds) {
        List<Clothes> clothes;
        if (clothesIds != null && !clothesIds.isEmpty()) {
            // 仅查询选中且属于该用户的衣物
            clothes = clothesMapper.selectBatchIds(clothesIds).stream()
                    .filter(c -> userId.equals(c.getUserId()))
                    .toList();
        } else if (useRag) {
            clothes = clothesMapper.selectList(new QueryWrapper<Clothes>().eq("user_id", userId));
        } else {
            clothes = Collections.emptyList();
        }
        User user = userMapper.selectById(userId);
        return aiUtil.buildRagContext(clothes, user);
    }

    @Override
    public String chatWithHistory(Long userId, String message, boolean useRag, List<Long> clothesIds) {
        String ragContext = buildRagContext(userId, useRag, clothesIds);
        String userPrompt = aiUtil.buildUserPrompt(message, ragContext);
        return chatClient.prompt()
                .system(aiUtil.buildSystemPrompt())
                .advisors(MessageChatMemoryAdvisor.builder(getMemory(userId)).build())
                .user(userPrompt)
                .call()
                .content();
    }

    @Override
    public Flux<String> streamChat(Long userId, String message, boolean useRag, List<Long> clothesIds) {
        String ragContext = buildRagContext(userId, useRag, clothesIds);
        String userPrompt = aiUtil.buildUserPrompt(message, ragContext);
        return chatClient.prompt()
                .system(aiUtil.buildSystemPrompt())
                .advisors(MessageChatMemoryAdvisor.builder(getMemory(userId)).build())
                .user(userPrompt)
                .stream()
                .content();
    }

    @Override
    public void saveHistory(Long userId, String message, String response, boolean useRag, int durationMs) {
        try {
            AiChatHistory history = new AiChatHistory();
            history.setUserId(userId);
            history.setMessage(message);
            history.setResponse(response);
            history.setUseRag(useRag ? 1 : 0);
            // token 估算：中文约 1 字 1 token，此处以字符数近似
            history.setTokenCount(Math.max(1, response == null ? 0 : response.length()));
            history.setModel(modelName);
            history.setDurationMs(durationMs);
            history.setCreatedAt(new Date());
            aiChatHistoryMapper.insert(history);
        } catch (Exception e) {
            log.warn("保存AI对话历史失败 userId={}", userId, e);
        }
    }
}
