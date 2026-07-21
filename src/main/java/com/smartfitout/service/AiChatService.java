package com.smartfitout.service;

import cn.hutool.core.util.StrUtil;
import com.smartfitout.common.constant.AiConstant;
import com.smartfitout.common.enums.ChatEventTypeEnum;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.dto.ChatMessageDTO;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.vo.ChatEventVO;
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
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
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

    /**
     * 流式ChatMemory + RAG + Token/耗时记录
     *
     * @param message        用户消息
     * @param conversationId 会话ID
     * @param clothesIds     手动选择的衣物ID列表（可选）
     */
    public Flux<ChatEventVO> chatStreamWithMemory(String message, String conversationId,
                                                  List<Long> clothesIds) {
        long startTime = System.currentTimeMillis();
        Long userId = UserContext.getUserId();
        //累积缓冲区，用来在流式输出过程中把 AI 回复的每一片拼成完整文本
        StringBuilder fullContent = new StringBuilder();

        // token 累计容器：Reactor 要求流内引用的外部变量为 final，故用原子类暂存
        AtomicInteger totalTokens = new AtomicInteger(0);

        // 1. 用 RAG 检索结果增强用户消息（无检索结果则原样发送）
        String enhancedMessage = buildEnhancedMessage(message, userId, clothesIds);

        // 2. 流式对话：每片文本包成 DATA(数据)事件，同时侧路记录 token、累积完整回复
        Flux<ChatEventVO> dataFlux = chatClient.prompt()
                .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .user(enhancedMessage)
                .toolContext(Map.of("userId", userId))
                .stream()
                .chatResponse()
                // 侧路：记录每次响应的 token 消耗（最后一片即总计），不阻塞主链路
                .doOnNext(cr -> Optional.ofNullable(extractTokenCount(cr)).ifPresent(totalTokens::set))
                // 主链路：ChatResponse → 文本片段
                .map(AiChatService::extractText)
                .filter(StrUtil::isNotBlank)
                // 累积成完整回复，流结束时落库
                .doOnNext(fullContent::append)
                // 每片文本包装成 DATA 事件
                .map(AiChatService::dataEvent)
                .doOnComplete(() -> saveHistory(message, fullContent.toString(), AiConstant.AI_MODEL,
                        conversationId, totalTokens.get(), (int) elapsedMs(startTime), userId));

        // 3. 流结束后追加 PARAM(参数/统计)事件 + STOP(停止)事件（defer 保证读到最终累计值）
        Flux<ChatEventVO> tailFlux = Flux.defer(() -> Flux.just(
                statsEvent(totalTokens.get(), elapsedMs(startTime)),
                stopEvent()
        ));

        return Flux.concat(dataFlux, tailFlux);
    }

    /** 数据事件：一段流式文本 */
    private static ChatEventVO dataEvent(String text) {
        return ChatEventVO.builder()
                .eventType(ChatEventTypeEnum.DATA.getValue())
                .eventData(text)
                .build();
    }

    /** 参数事件：本轮 token 数与耗时统计 */
    private static ChatEventVO statsEvent(int tokenCount, long durationMs) {
        return ChatEventVO.builder()
                .eventType(ChatEventTypeEnum.PARAM.getValue())
                .eventData(Map.of("tokenCount", tokenCount, "durationMs", durationMs))
                .build();
    }

    /** 停止事件：通知前端本轮对话结束 */
    private static ChatEventVO stopEvent() {
        return ChatEventVO.builder()
                .eventType(ChatEventTypeEnum.STOP.getValue())
                .eventData("[DONE]")
                .build();
    }

    /** 拼接 RAG 上下文与用户消息：有检索结果则前置，否则原样返回 */
    private String buildEnhancedMessage(String message, Long userId, List<Long> clothesIds) {
        String ragContext = buildRagContext(message, userId, clothesIds);
        return (ragContext != null && !ragContext.isEmpty())
                ? ragContext + "\n\n" + message
                : message;
    }

    /** 从 ChatResponse 中提取文本（无内容返回 null，交由 filter 丢弃） */
    private static String extractText(ChatResponse cr) {
        return Optional.ofNullable(cr.getResult())
                .map(r -> r.getOutput().getText())
                .orElse(null);
    }

    /** 提取总 token 数（无用量信息返回 null） */
    private static Integer extractTokenCount(ChatResponse cr) {
        return Optional.ofNullable(cr.getMetadata())
                .map(m -> m.getUsage())
                .map(u -> u.getTotalTokens())
                .orElse(null);
    }

    /** 当前已耗时（毫秒） */
    private static long elapsedMs(long startTime) {
        return System.currentTimeMillis() - startTime;
    }

    /**
     * 构建 RAG 上下文：搜索穿搭广场内容增强搭配分析 + 手动选择的衣物
     */
    private String buildRagContext(String message, Long userId, List<Long> clothesIds) {
        StringBuilder ctx = new StringBuilder();

        // 1. RAG 增强：搜索穿搭广场相关内容作为搭配分析参考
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
                             String conversationId, Integer tokenCount, Integer durationMs, Long userId) {
        AiChatHistory record = new AiChatHistory();
        record.setConversationId(conversationId);
        record.setMessage(message);
        record.setResponse(response);
        record.setModel(model);
        record.setCreatedAt(new Date());
        record.setUserId(userId);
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
