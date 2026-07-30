package com.smartfitout.aiservice.impl;

import cn.hutool.core.util.StrUtil;
import com.smartfitout.aiservice.AiChatHistoryService;
import com.smartfitout.aiservice.AiChatService;
import com.smartfitout.aiservice.FashionKnowledgeRagService;
import com.smartfitout.common.constant.AiConstant;
import com.smartfitout.common.enums.ChatEventTypeEnum;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.vo.ChatEventVO;
import com.smartfitout.service.ClothesService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Service
@AllArgsConstructor
@Slf4j
public class AiChatServiceImpl implements AiChatService {

    private ChatClient chatClient;
    private ChatMemory chatMemory;
    private AiChatHistoryService aiChatHistoryService;
    private ClothesService clothesService;
    private FashionKnowledgeRagService fashionKnowledgeRagService;

    /**
     * DashScope 模型调用并发闸：按用户维度限流，不同用户可并行调用。
     * permits=1：同一用户同一时刻只允许 1 个请求打到 DashScope；可按套餐额度调大。
     */
    private final ConcurrentHashMap<Long, Semaphore> userSemaphores = new ConcurrentHashMap<>();

    @Override
    public Flux<ChatEventVO> chatStreamWithMemory(String message, String conversationId,
                                                  List<Long> clothesIds, boolean useMemory) {
        long startTime = System.currentTimeMillis();
        Long userId = UserContext.getUserId();
        //累积缓冲区，用来在流式输出过程中把 AI 回复的每一片拼成完整文本
        StringBuilder fullContent = new StringBuilder();

        // token 累计容器：Reactor 要求流内引用的外部变量为 final，故用原子类暂存
        // 绕过 final 限制 + 顺带保证线程安全
        AtomicInteger totalTokens = new AtomicInteger(0);

        // 1. 构建 RAG 增强消息（知识库语义检索 + 用户手动选择的衣物）
        String ragContext = buildRagContext(message, clothesIds);
        String enhancedMessage = (ragContext != null && !ragContext.isEmpty())
                ? ragContext + "\n\n" + message
                : message;

        // 2. 并发闸：按用户维度限流，同用户串行化调用防 429，不同用户可并行。
        //    最多等 15s 抢占一个槽位，抢不到则直接返回"繁忙"提示，不调模型（避免砸限流端点）。
        Long slotKey = userId != null ? userId : 0L;
        Semaphore userSlot = userSemaphores.computeIfAbsent(slotKey, k -> new Semaphore(1));
        boolean slotAcquired;
        try {
            slotAcquired = userSlot.tryAcquire(15, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            slotAcquired = false;
        }
        if (!slotAcquired) {
            log.warn("[AI并发闸] 等待15s未获取到模型调用槽位，返回繁忙提示。userId={}", userId);
            return Flux.just(
                    dataEvent("您上一条消息还在处理中，请稍候片刻再试～"),
                    statsEvent(0, elapsedMs(startTime)),
                    stopEvent()
            );
        }

        // 3. 流式对话：每片文本包成 DATA(数据)事件，同时侧路记录 token、累积完整回复
        //    （已移除 reactive retryWhen：Spring AI 流式 MessageAggregator 为热发布者，
        //     重订阅会重放缓存错误而非发起新请求，退避重试在此不可靠且放大错误。）
        try {
            var promptSpec = chatClient.prompt()
                    .user(enhancedMessage)
                    .toolContext(Map.of("userId", userId));
            // 记忆开关：保养建议等一次性请求无需加载历史上下文，减少 token 消耗
            if (useMemory) {
                promptSpec.advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                        .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId));
            }
            Flux<ChatEventVO> dataFlux = promptSpec.stream()
                    .chatResponse()
                    // 侧路：记录每次响应的 token 消耗（最后一片即总计），不阻塞主链路
                    .doOnNext(cr -> Optional.ofNullable(extractTokenCount(cr)).ifPresent(totalTokens::set))
                    // 主链路：ChatResponse → 文本片段
                    .map(AiChatServiceImpl::extractText)
                    .filter(StrUtil::isNotBlank)
                    // 累积成完整回复，流结束时落库
                    .doOnNext(fullContent::append)
                    // 每片文本包装成 DATA 事件
                    .map(AiChatServiceImpl::dataEvent)
                    .doOnComplete(() -> {
                        // 无记忆模式（保养建议等）不落对话历史，避免污染会话列表
                        if (useMemory) {
                            saveHistory(message, fullContent.toString(), AiConstant.AI_MODEL,
                                    conversationId, totalTokens.get(), (int) elapsedMs(startTime), userId);
                        }
                    })
                    // 错误降级：DashScope 超时/429限流/其他异常 → 返回友好提示而非抛异常
                    .onErrorResume(error -> {
                        String errMsg = error.getMessage() != null ? error.getMessage() : "";
                        if (errMsg.contains("Timeout") || errMsg.contains("timeout")) {
                            log.warn("[AI超时] 模型响应超时，userId={}, msg={}", userId, errMsg);
                            return Flux.just(
                                    dataEvent("抱歉，AI 顾问思考时间过长，请稍后再试～"),
                                    statsEvent(0, elapsedMs(startTime)),
                                    stopEvent()
                            );
                        } else if (errMsg.contains("429") || errMsg.contains("Rate limit") || errMsg.contains("Throttling")) {
                            log.warn("[AI限流] DashScope 429，userId={}, msg={}", userId, errMsg);
                            return Flux.just(
                                    dataEvent("当前咨询人数较多，AI 顾问忙不过来啦，稍后再试～"),
                                    statsEvent(0, elapsedMs(startTime)),
                                    stopEvent()
                            );
                        } else {
                            log.error("[AI异常] DashScope 调用失败，userId={}, msg={}", userId, errMsg, error);
                            return Flux.just(
                                    dataEvent("AI 顾问遇到了一点问题，请稍后再试～"),
                                    statsEvent(0, elapsedMs(startTime)),
                                    stopEvent()
                            );
                        }
                    })
                    // 流终止（正常/异常/取消）时释放该用户的并发闸槽位
                    .doFinally(sig -> userSlot.release());

            // 4. 流结束后追加 PARAM(参数/统计)事件 + STOP(停止)事件（defer 保证读到最终累计值）
            Flux<ChatEventVO> tailFlux = Flux.defer(() -> Flux.just(
                    statsEvent(totalTokens.get(), elapsedMs(startTime)),
                    stopEvent()
            ));

            return Flux.concat(dataFlux, tailFlux);
        } catch (Exception e) {
            userSlot.release();
            log.error("[AI异常] 构建流式请求失败, userId={}", userId, e);
            return Flux.just(
                    dataEvent("AI 顾问遇到了一点问题，请稍后再试～"),
                    statsEvent(0, elapsedMs(startTime)),
                    stopEvent()
            );
        }
    }

    @Override
    public String generateSummary(String content) {
        String prompt = "请根据以下穿搭方案内容，生成一句简短的摘要（不超过50个字，不要加引号或标点，直接输出摘要文字）：\n\n"
                + content.substring(0, Math.min(content.length(), 1000));
        String summary = chatClient.prompt()
                .user(prompt)
                .call()
                .content();
        if (summary != null) {
            summary = summary.trim().replaceAll("[\"“”《》\n\r]", "");
            if (summary.length() > 100) summary = summary.substring(0, 100);
        }
        return summary;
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

    /** 从 ChatResponse 中提取文本（无内容返回 null，交由 filter 丢弃） */
    private static String extractText(ChatResponse cr) {
        return Optional.of(cr.getResult())
                .map(r -> r.getOutput().getText())
                .orElse(null);
    }

    /** 提取总 token 数（无用量信息返回 null） */
    private static Integer extractTokenCount(ChatResponse cr) {
        return Optional.of(cr.getMetadata())
                .map(ChatResponseMetadata::getUsage)
                .map(Usage::getTotalTokens)
                .orElse(null);
    }

    /** 当前已耗时（毫秒） */
    private static long elapsedMs(long startTime) {
        return System.currentTimeMillis() - startTime;
    }

    /**
     * 构建 RAG 上下文：穿搭知识库语义检索 + 手动选择的衣物
     * 设计思路：
     * - 衣柜衣物查询已交给 Tool（queryClothes），不再在 RAG 中重复做向量检索
     * - 广场内容搜索已交给 Tool（searchOutfitSquare），不再用 LIKE 重复检索
     * - RAG 专注于"补充专业知识"：色彩理论、体型指南、场景着装、面料保养等
     * - 手动选择的衣物仍然直接注入（用户明确指定的参考，不需要语义匹配）
     */
    private String buildRagContext(String message, List<Long> clothesIds) {
        StringBuilder ctx = new StringBuilder();

        // 1. 穿搭知识库 RAG：语义召回最相关的专业知识片段（色彩/体型/场景/保养）
        try {
            List<String> knowledge = fashionKnowledgeRagService.searchRelevantKnowledge(message, 3);
            if (knowledge != null && !knowledge.isEmpty()) {
                ctx.append("[穿搭知识参考]\n");
                ctx.append(String.join("\n\n", knowledge)).append("\n\n");
            }
        } catch (Exception e) {
            log.warn("知识库RAG检索失败，跳过: {}", e.getMessage());
        }

        // 2. 手动选择的衣物：根据 ID 列表查询详情（用户明确指定，直接注入）
        if (clothesIds != null && !clothesIds.isEmpty()) {
            try {
                List<Clothes> selectedClothes = clothesService.listByIds(clothesIds);
                if (!selectedClothes.isEmpty()) {
                    if (!ctx.isEmpty()) ctx.append("\n\n");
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

        return !ctx.isEmpty() ? ctx.toString() : null;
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

}
