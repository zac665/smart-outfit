package com.smartfitout.service;

import com.smartfitout.common.constant.AiConstant;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.dto.ChatMessageDTO;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.Content;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
@Slf4j
public class AiChatService {

    private ChatClient chatClient;
    private ChatMemory chatMemory;
    private AiChatHistoryService aiChatHistoryService;
    private ContentService contentService;
    private ClothesService clothesService;

    //非流式对话
    public String chat(String message) {
        return chatClient.prompt()
                .user(message)
                .call()//非流式返回结果
                .content();//从结果取出纯文本
    }

    //流式对话
    public Flux<String> chatStream(String message) {
        return chatClient.prompt()
                .user(message)
                .stream()//流式返回结果
                .content();//Flux<String> 每个元素是一小段文本
    }

    //多轮：非流式,手写history
    public String chatWithHistory(String message, List<ChatMessageDTO> history) {
        return chatClient.prompt()
                .messages(toMessages(history))//先放历史
                .user(message)
                .call()
                .content();
    }

    //多轮：流式,手写history
    public Flux<String> chatStreamWithHistory(String message, List<ChatMessageDTO> history) {
        return chatClient.prompt()
                .messages(toMessages(history))
                .user(message)
                .stream()
                .content();
    }

    //ChatMemory自动管理历史
    public String ChatWithMemory(String message, String conversationId) {
        Long userId = UserContext.getUserId();
        String answer = chatClient.prompt()
                .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .advisors(a -> a.param(chatMemory.CONVERSATION_ID, conversationId))
                .user(message)
                .toolContext(Map.of("userId", userId))
                .call()
                .content();
        saveHistory(message, answer, AiConstant.AI_MODEL, conversationId, 0, null, null, userId);
        return answer;
    }

    /**
     * 流式ChatMemory + RAG + Token/耗时记录
     * @param message 用户消息
     * @param conversationId 会话ID
     * @param useRag 是否启用RAG向量检索
     * @param clothesIds 手动选择的衣物ID列表（可选）
     */
    public Flux<String> chatStreamWithMemory(String message, String conversationId,
                                              Boolean useRag, List<Long> clothesIds) {
        long startTime = System.currentTimeMillis();
        StringBuilder fullContent = new StringBuilder();
        Long userId = UserContext.getUserId();

        // 构建RAG上下文（默认启用RAG检索）
        String ragContext = buildRagContext(message, userId, useRag != null ? useRag : true, clothesIds);
        String enhancedMessage;
        if (ragContext != null && !ragContext.isEmpty()) {
            enhancedMessage = ragContext + "\n\n" + message;
        } else {
            enhancedMessage = message;
        }

        final int[] tokenCount = {0};

        // 使用 chatResponse() 而非 content() 以访问 metadata 中的 token 信息
        Flux<ChatResponse> chatResponseFlux = chatClient.prompt()
                .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .advisors(a -> a.param(chatMemory.CONVERSATION_ID, conversationId))
                .user(enhancedMessage)
                .toolContext(Map.of("userId", userId))
                .stream()
                .chatResponse();

        // 将 ChatResponse 转为文本流，并在最后追加 stats 事件
        Flux<String> contentFlux = chatResponseFlux
                .map(chatResponse -> {
                    // 尝试提取 token 信息（通常在最后一个 response 中）
                    if (chatResponse.getMetadata() != null && chatResponse.getMetadata().getUsage() != null) {
                        tokenCount[0] = (int) chatResponse.getMetadata().getUsage().getTotalTokens();
                    }
                    if (chatResponse.getResult() != null && chatResponse.getResult().getOutput() != null) {
                        return chatResponse.getResult().getOutput().getText();
                    }
                    return "";
                })
                .filter(text -> text != null && !text.isEmpty())
                .doOnNext(piece -> fullContent.append(piece))
                .doOnComplete(() -> {
                    long durationMs = System.currentTimeMillis() - startTime;
                    boolean isRag = useRag == null || Boolean.TRUE.equals(useRag);
                    try {
                        saveHistory(message, fullContent.toString(), AiConstant.AI_MODEL,
                                conversationId, isRag ? 1 : 0, tokenCount[0], (int) durationMs, userId);
                    } catch (Exception e) {
                        log.error("保存对话记录失败: {}", e.getMessage(), e);
                    }
                });

        // 在流结束后发送 stats 事件 + [DONE] 信号
        Flux<String> statsFlux = Flux.defer(() -> {
            long durationMs = System.currentTimeMillis() - startTime;
            String statsJson = String.format(
                    "{\"type\":\"stats\",\"tokenCount\":%d,\"durationMs\":%d}",
                    tokenCount[0], durationMs);
            // 先发 stats，再发 [DONE] 让前端明确结束
            return Flux.just(statsJson, "[DONE]");
        });

        return Flux.concat(contentFlux, statsFlux);
    }

    /**
     * 构建 RAG 上下文：搜索穿搭广场内容增强搭配分析 + 手动选择的衣物
     */
    private String buildRagContext(String message, Long userId, Boolean useRag, List<Long> clothesIds) {
        StringBuilder ctx = new StringBuilder();

        // 1. RAG 增强：搜索穿搭广场相关内容作为搭配分析参考
        if (Boolean.TRUE.equals(useRag)) {
            try {
                // 提取关键词用于搜索
                String keyword = extractSearchKeyword(message);
                List<Content> relevantContents = contentService.lambdaQuery()
                        .eq(Content::getStatus, "published")
                        .and(wrapper -> {
                            wrapper.like(Content::getTitle, keyword)
                                    .or()
                                    .like(Content::getSummary, keyword)
                                    .or()
                                    .like(Content::getContent, keyword);
                            // 如果有关键标签，也按标签搜索
                            if (keyword.length() <= 10) {
                                wrapper.or().like(Content::getTags, keyword);
                            }
                        })
                        .orderByDesc(Content::getLikes)
                        .last("LIMIT 3")
                        .list();

                if (!relevantContents.isEmpty()) {
                    ctx.append("[穿搭搭配分析参考 - RAG增强检索]\n");
                    for (Content c : relevantContents) {
                        ctx.append("### ").append(c.getTitle()).append("\n");
                        if (c.getCategory() != null) ctx.append("- 分类: ").append(c.getCategory()).append("\n");
                        if (c.getSummary() != null) ctx.append("- 摘要: ").append(c.getSummary()).append("\n");
                        if (c.getTags() != null && !c.getTags().isEmpty()) {
                            ctx.append("- 标签: ").append(String.join(", ", c.getTags())).append("\n");
                        }
                        if (c.getContent() != null) {
                            // 截取前300字避免过长
                            String text = c.getContent().length() > 300
                                    ? c.getContent().substring(0, 300) + "..."
                                    : c.getContent();
                            ctx.append("- 内容: ").append(text).append("\n");
                        }
                        ctx.append("\n");
                    }
                }
            } catch (Exception e) {
                log.warn("RAG穿搭内容检索失败，跳过: {}", e.getMessage());
            }
        }

        // 2. 手动选择的衣物：根据 ID 列表查询详情
        if (clothesIds != null && !clothesIds.isEmpty()) {
            try {
                List<Clothes> selectedClothes = clothesService.listByIds(clothesIds);
                if (!selectedClothes.isEmpty()) {
                    if (ctx.length() > 0) ctx.append("\n\n");
                    ctx.append("[用户指定参考衣物]\n");
                    List<String> descs = selectedClothes.stream()
                            .map(this::formatClothesDescription)
                            .collect(Collectors.toList());
                    ctx.append(String.join("\n", descs));
                }
            } catch (Exception e) {
                log.warn("查询指定衣物失败，跳过: {}", e.getMessage());
            }
        }

        return ctx.length() > 0 ? ctx.toString() : null;
    }

    /**
     * 格式化单件衣物描述（供 prompt 使用）
     */
    private String formatClothesDescription(Clothes c) {
        StringBuilder sb = new StringBuilder();
        if (c.getColor() != null) sb.append("[").append(c.getColor()).append("] ");
        sb.append(c.getName());
        if (c.getCategory() != null) sb.append(", 分类:").append(c.getCategory());
        if (c.getSeason() != null) sb.append(", 季节:").append(c.getSeason());
        if (c.getMaterial() != null) sb.append(", 材质:").append(c.getMaterial());
        if (c.getTags() != null && !c.getTags().isEmpty()) {
            sb.append(", 标签:").append(String.join(",", c.getTags()));
        }
        if (c.getImage() != null) sb.append(", 图片:").append(c.getImage());
        return sb.toString();
    }

    //保存对话记录（完整版）
    private void saveHistory(String message, String response, String model,
                             String conversationId, int useRag, Integer tokenCount, Integer durationMs, Long userId) {
        AiChatHistory record = new AiChatHistory();
        record.setConversationId(conversationId);
        record.setMessage(message);
        record.setResponse(response);
        record.setModel(model);
        record.setCreatedAt(new Date());
        record.setUserId(userId);
        record.setUseRag(useRag);
        record.setTokenCount(tokenCount);
        record.setDurationMs(durationMs);
        aiChatHistoryService.save(record);
    }

    /**
     * 从用户消息中提取搜索关键词，用于穿搭内容 RAG 检索
     * 去除常见动词/助词，保留核心主题词
     */
    private String extractSearchKeyword(String message) {
        if (message == null || message.isEmpty()) return "穿搭";

        // 去除常见无意义词，提取核心关键词
        String cleaned = message
                .replaceAll("帮我|推荐|建议|请问|请问|搭配|看看|查找|搜索|给我|我想|帮我", "")
                .replaceAll("今日|今天|明天|这个|那个|一些|一套|怎么|如何|可以|能|的|吗|呢|吧|呀|啊", "")
                .replaceAll("[？?！!。，,\\s]+", " ")
                .trim();

        if (cleaned.isEmpty()) return "穿搭";

        // 取前 10 个字符作为关键词
        return cleaned.length() > 10 ? cleaned.substring(0, 10) : cleaned;
    }

    // 手写版用到的旧工具方法
    private List<Message> toMessages(List<ChatMessageDTO> history) {
        List<Message> messages = new ArrayList<>();
        if (history == null) {
            return messages;
        }
        for (ChatMessageDTO h : history) {
            if ("assistant".equals(h.getRole())) {
                messages.add(new AssistantMessage(h.getContent()));
            } else {
                messages.add(new UserMessage(h.getContent()));
            }
        }
        return messages;
    }
}
