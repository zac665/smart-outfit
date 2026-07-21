package com.smartfitout.aiservice.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smartfitout.config.RedisChatMemoryRepository;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.vo.ConversationVO;
import com.smartfitout.aiservice.AiChatHistoryService;
import com.smartfitout.mapper.AiChatHistoryMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
* @author 沈浩冬
* @description 针对表【ai_chat_history(AI对话历史表)】的数据库操作Service实现
* @createDate 2026-07-16 15:56:58
*/
@Slf4j
@Service
@RequiredArgsConstructor
public class AiChatHistoryServiceImpl extends ServiceImpl<AiChatHistoryMapper, AiChatHistory>
    implements AiChatHistoryService {

    private final RedisChatMemoryRepository redisChatMemoryRepository;

    @Override
    public List<ConversationVO> getConversationList(Long userId) {
        // 查询该用户所有历史记录（按时间升序，便于取首条消息作为标题）
        List<AiChatHistory> allRecords = list(
                new LambdaQueryWrapper<AiChatHistory>()
                        .eq(AiChatHistory::getUserId, userId)
                        .orderByAsc(AiChatHistory::getCreatedAt)
        );
        if (allRecords.isEmpty()) {
            return List.of();
        }

        // 按 conversationId 分组
        Map<String, ConversationVO> convMap = new LinkedHashMap<>();
        for (AiChatHistory record : allRecords) {
            String cid = record.getConversationId();
            ConversationVO conv = convMap.get(cid);
            if (conv == null) {
                // 首次出现：用首条用户消息前20字作为标题
                String title = record.getMessage() != null
                        ? record.getMessage().substring(0, Math.min(20, record.getMessage().length()))
                        : "对话";
                conv = ConversationVO.builder()
                        .conversationId(cid)
                        .title(title)
                        .lastMessageTime(record.getCreatedAt())
                        .messageCount(0)
                        .build();
                convMap.put(cid, conv);
            }
            // 更新最后消息时间和计数
            conv.setMessageCount(conv.getMessageCount() + 1);
            conv.setLastMessageTime(record.getCreatedAt());
        }

        // 按最后活跃时间降序排列
        List<ConversationVO> result = new ArrayList<>(convMap.values());
        result.sort(Comparator.comparing(ConversationVO::getLastMessageTime, Comparator.nullsLast(Comparator.reverseOrder())));
        return result;
    }

    @Override
    public boolean deleteConversation(String conversationId, Long userId) {
        if (conversationId == null || conversationId.isEmpty() || userId == null) {
            return false;
        }

        // 1. 删除数据库历史记录（带 userId 安全校验）
        boolean deleted = remove(
                new LambdaQueryWrapper<AiChatHistory>()
                        .eq(AiChatHistory::getConversationId, conversationId)
                        .eq(AiChatHistory::getUserId, userId)
        );
        if (!deleted) {
            log.warn("删除会话失败：未找到匹配记录, conversationId={}, userId={}", conversationId, userId);
            return false;
        }

        // 2. 删除 Redis 中的对话记忆（ChatMemory）
        try {
            redisChatMemoryRepository.deleteByConversationId(conversationId);
        } catch (Exception e) {
            log.warn("删除 Redis 对话记忆失败, conversationId={}: {}", conversationId, e.getMessage());
            // DB 已删，不因 Redis 失败而回滚
        }

        log.info("删除会话成功: conversationId={}, userId={}, 删除记录数={}", conversationId, userId, deleted);
        return true;
    }
}
