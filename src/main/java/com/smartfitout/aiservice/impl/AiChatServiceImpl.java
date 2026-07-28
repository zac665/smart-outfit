package com.smartfitout.aiservice.impl;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartfitout.aiservice.AiChatHistoryService;
import com.smartfitout.aiservice.AiChatService;
import com.smartfitout.aiservice.ClothesRagService;
import com.smartfitout.common.constant.AiConstant;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.constant.RedisTimeConstant;
import com.smartfitout.common.enums.ChatEventTypeEnum;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.Content;
import com.smartfitout.pojo.vo.ChatEventVO;
import com.smartfitout.service.ClothesService;
import com.smartfitout.service.ContentService;
import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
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
    private ContentService contentService;
    private ClothesService clothesService;
    private ClothesRagService clothesRagService;
    private StringRedisTemplate stringRedisTemplate;
    private ObjectMapper objectMapper;

    /**
     * DashScope 模型调用并发闸：按用户维度限流，不同用户可并行调用。
     * permits=1：同一用户同一时刻只允许 1 个请求打到 DashScope；可按套餐额度调大。
     */
    private final ConcurrentHashMap<Long, Semaphore> userSemaphores = new ConcurrentHashMap<>();

    @Override
    public Flux<ChatEventVO> chatStreamWithMemory(String message, String conversationId,
                                                  List<Long> clothesIds) {
        long startTime = System.currentTimeMillis();
        Long userId = UserContext.getUserId();
        //累积缓冲区，用来在流式输出过程中把 AI 回复的每一片拼成完整文本
        StringBuilder fullContent = new StringBuilder();

        // token 累计容器：Reactor 要求流内引用的外部变量为 final，故用原子类暂存
        AtomicInteger totalTokens = new AtomicInteger(0);

        // 1. 构建 RAG 增强消息（穿搭广场内容检索结果走 Redis 缓存）
        String ragContext = buildRagContext(message, userId, clothesIds);
        String enhancedMessage = (ragContext != null && !ragContext.isEmpty())
                ? ragContext + "\n\n" + message
                : message;

        // 2. 响应缓存：仅对"纯文本、无衣物ID、无RAG上下文"的通用问题生效，命中直接返回
        if (isCacheable(userId, message, clothesIds, ragContext)) {
            String cached = getCachedResponse(userId, message);
            if (cached != null) {
                log.info("[AI响应缓存命中] userId={}", userId);
                return buildCachedFlux(cached, message, conversationId, startTime, userId);
            }
        }

        // 3. 并发闸：按用户维度限流，同用户串行化调用防 429，不同用户可并行。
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

        // 4. 流式对话：每片文本包成 DATA(数据)事件，同时侧路记录 token、累积完整回复
        //    （已移除 reactive retryWhen：Spring AI 流式 MessageAggregator 为热发布者，
        //     重订阅会重放缓存错误而非发起新请求，退避重试在此不可靠且放大错误。）
        try {
            var promptSpec = chatClient.prompt()
                    .advisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .user(enhancedMessage)
                    .toolContext(Map.of("userId", userId));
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
                    .doOnComplete(() -> saveHistory(message, fullContent.toString(), AiConstant.AI_MODEL,
                            conversationId, totalTokens.get(), (int) elapsedMs(startTime), userId))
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

            // 5. 可缓存请求：流结束后把完整回复写入 Redis 响应缓存（10分钟），避免重复消耗
            if (isCacheable(userId, message, clothesIds, ragContext)) {
                dataFlux = dataFlux.doOnComplete(() -> setCachedResponse(userId, message, fullContent.toString(), totalTokens.get()));
            }

            // 6. 流结束后追加 PARAM(参数/统计)事件 + STOP(停止)事件（defer 保证读到最终累计值）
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
            summary = summary.trim().replaceAll("[\"\u201c\u201d\u300a\u300b\n\r]", "");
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

    /**
     * 是否可走响应缓存：仅"纯文本、无衣物ID、无RAG个性化上下文"的通用问题
     * 命中则直接返回缓存结果，完全不调用模型，避免重复消耗 token
     */
    private boolean isCacheable(Long userId, String message, List<Long> clothesIds, String ragContext) {
        if (userId == null || message == null || message.isBlank()) return false;
        if (clothesIds != null && !clothesIds.isEmpty()) return false;
        if (ragContext != null && !ragContext.isEmpty()) return false;
        return true;
    }

    private String getCachedResponse(Long userId, String message) {
        if (userId == null) return null;
        try {
            return stringRedisTemplate.opsForValue().get(
                    RedisKeyConstant.AI_CHAT_RESPONSE_KEY + userId + ":" + normalize(message));
        } catch (Exception e) {
            log.warn("AI响应缓存读取失败，降级为直连模型: {}", e.getMessage());
            return null;
        }
    }

    private void setCachedResponse(Long userId, String message, String text, int tokens) {
        if (userId == null || text == null || text.isEmpty()) return;
        try {
            String json = objectMapper.writeValueAsString(Map.of("text", text, "tokens", tokens));
            stringRedisTemplate.opsForValue().set(
                    RedisKeyConstant.AI_CHAT_RESPONSE_KEY + userId + ":" + normalize(message),
                    json, RedisTimeConstant.AI_RESP_CACHE_EXPIRE, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("AI响应缓存写入失败，忽略: {}", e.getMessage());
        }
    }

    /** 缓存命中时回放成与正常流式一致的事件序列（DATA → PARAM → STOP） */
    private Flux<ChatEventVO> buildCachedFlux(String cachedJson, String message,
                                              String conversationId, long startTime, Long userId) {
        String text;
        int tokens = 0;
        try {
            JsonNode node = objectMapper.readTree(cachedJson);
            text = node.get("text").asText();
            tokens = node.get("tokens").asInt(0);
        } catch (Exception e) {
            text = cachedJson; // 兼容仅存纯文本的早期格式
        }
        final String finalText = text;
        final int finalTokens = tokens;
        Flux<ChatEventVO> flux = Flux.just(
                dataEvent(finalText),
                statsEvent(finalTokens, (int) elapsedMs(startTime)),
                stopEvent());
        // 缓存命中：直接回放事件序列，不再落库。
        // 响应缓存按 userId+归一化消息共享，命中时若重复写历史会把同一问题写入不同 conversationId，造成跨会话历史污染。
        return flux;
    }

    private static String normalize(String message) {
        return message == null ? "" : message.trim().toLowerCase();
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
     * 构建 RAG 上下文：衣物向量检索 + 穿搭广场内容检索 + 手动选择的衣物
     */
    private String buildRagContext(String message, Long userId, List<Long> clothesIds) {
        StringBuilder ctx = new StringBuilder();

        // 1. 衣物向量 RAG 检索：根据用户问题自动检索衣柜中最相关的衣物（ClothesRagService）
        if (userId != null) {
            try {
                List<String> relevantClothes = clothesRagService.searchRelevantClothes(message, userId, 3);
                if (relevantClothes != null && !relevantClothes.isEmpty()) {
                    ctx.append("[用户衣柜相关衣物 - 向量检索]\n");
                    ctx.append(String.join("\n", relevantClothes)).append("\n\n");
                }
            } catch (Exception e) {
                log.warn("衣物向量检索失败，跳过: {}", e.getMessage());
            }
        }

        // 2. RAG 增强：搜索穿搭广场相关内容作为搭配分析参考（结果走 Redis 缓存，5分钟）
        try {
            String contentRag = getCachedContentRag(userId, message);
            if (contentRag != null && !contentRag.isEmpty()) {
                ctx.append(contentRag);
            }
        } catch (Exception e) {
            log.warn("RAG穿搭内容检索失败，跳过: {}", e.getMessage());
        }

        // 3. 手动选择的衣物：根据 ID 列表查询详情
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
     * 带 Redis 缓存的穿搭广场内容 RAG 检索：相同 userId + 完整归一化问题 5 分钟内复用，避免重复检索+注入。
     * 缓存 key 必须用完整归一化消息，不能用粗粒度 extractSearchKeyword 的前 10 字，
     * 否则"白衬衫怎么搭"与"白衬衫怎么洗"会共享同一份 RAG 上下文，导致张冠李戴。
     */
    private String getCachedContentRag(Long userId, String message) {
        String keyword = extractSearchKeyword(message);
        if (userId == null) {
            return buildContentRag(keyword);
        }
        String cacheKey = RedisKeyConstant.AI_RAG_CONTEXT_KEY + userId + ":" + normalize(message);
        try {
            String cached = stringRedisTemplate.opsForValue().get(cacheKey);
            if (cached != null) {
                return cached; // 空串表示"无结果"，同样复用
            }
        } catch (Exception e) {
            log.warn("RAG缓存读取失败，降级为直查: {}", e.getMessage());
        }
        String rag = buildContentRag(keyword);
        try {
            stringRedisTemplate.opsForValue().set(cacheKey, rag == null ? "": rag,
                    RedisTimeConstant.AI_RAG_CACHE_EXPIRE, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("RAG缓存写入失败，忽略: {}", e.getMessage());
        }
        return rag;
    }

    /** 执行穿搭广场内容检索并渲染为 RAG 上下文文本（无结果返回 null） */
    private String buildContentRag(String keyword) {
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
                .last("LIMIT 2")
                .list();

        if (relevantContents.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("[穿搭搭配分析参考 - RAG增强检索]\n");
        for (Content c : relevantContents) {
            sb.append("### ").append(c.getTitle()).append("\n");
            if (c.getCategory() != null) sb.append("- 分类: ").append(c.getCategory()).append("\n");
            if (c.getSummary() != null) sb.append("- 摘要: ").append(c.getSummary()).append("\n");
            if (c.getTags() != null && !c.getTags().isEmpty()) {
                sb.append("- 标签: ").append(String.join(", ", c.getTags())).append("\n");
            }
            if (c.getContent() != null) {
                // 截取前200字避免过长
                String text = c.getContent().length() > 200
                        ? c.getContent().substring(0, 200) + "..."
                        : c.getContent();
                sb.append("- 内容: ").append(text).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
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
                .replaceAll("帮我|推荐|建议|请问|搭配|看看|查找|搜索|给我|我想", "")
                .replaceAll("今日|今天|明天|这个|那个|一些|一套|怎么|如何|可以|能|的|吗|呢|吧|呀|啊", "")
                .replaceAll("[？?！!。，,\\s]+", " ")
                .trim();

        if (cleaned.isEmpty()) return "穿搭";

        // 取前 10 个字符作为关键词
        return cleaned.length() > 10 ? cleaned.substring(0, 10) : cleaned;
    }

}
