package com.smartfitout.aiservice;

import com.smartfitout.pojo.vo.ChatEventVO;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * AI 对话服务接口
 */
public interface AiChatService {

    /**
     * 流式ChatMemory + RAG + Token/耗时记录
     *
     * @param message        用户消息
     * @param conversationId 会话ID
     * @param clothesIds     手动选择的衣物ID列表（可选）
     * @param useMemory      是否启用对话记忆（false 则不加载历史上下文，减少 token 消耗）
     * @return 事件流
     */
    Flux<ChatEventVO> chatStreamWithMemory(String message, String conversationId, List<Long> clothesIds, boolean useMemory);

    /**
     * AI 生成穿搭内容摘要（同步短调用）
     *
     * @param content 穿搭方案正文
     * @return 摘要文本
     */
    String generateSummary(String content);
}
