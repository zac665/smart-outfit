package com.smartfitout.AiService;

import reactor.core.publisher.Flux;

import java.util.List;

/**
 * AI 对话服务
 * - chatWithHistory：同步对话（带历史记忆）
 * - streamChat：SSE 流式对话（逐字输出）
 * - saveHistory：落库对话历史
 */
public interface AiChatService {

    /** 同步对话（带历史记忆） */
    String chatWithHistory(Long userId, String message, boolean useRag, List<Long> clothesIds);

    /** SSE 流式对话，返回逐字 Flux */
    Flux<String> streamChat(Long userId, String message, boolean useRag, List<Long> clothesIds);

    /** 保存一次对话历史 */
    void saveHistory(Long userId, String message, String response, boolean useRag, int durationMs);
}
