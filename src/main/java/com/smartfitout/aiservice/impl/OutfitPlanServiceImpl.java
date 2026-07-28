package com.smartfitout.aiservice.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smartfitout.common.enums.ChatEventTypeEnum;
import com.smartfitout.mapper.OutfitPlanMapper;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.pojo.vo.ChatEventVO;
import com.smartfitout.aiservice.function.AiTools;
import com.smartfitout.pojo.entity.User;
import com.smartfitout.service.ClothesService;
import com.smartfitout.service.UserService;
import com.smartfitout.aiservice.OutfitPlanService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.SignalType;

import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutfitPlanServiceImpl extends ServiceImpl<OutfitPlanMapper, OutfitPlan>
        implements OutfitPlanService {

    private final ChatClient chatClient;
    private final ClothesService clothesService;
    private final UserService userService;

    /** 模型调用并发闸：按用户维度限流，与对话接口一致，避免 DashScope 429 */
    private final ConcurrentHashMap<Long, Semaphore> userSemaphores = new ConcurrentHashMap<>();

    /**
     * 启动恢复：服务重启后，将所有 DB 中仍为 processing 状态的任务标记为 failed。
     * 流式生成随进程终止，重启后这些任务实际已中断无法完成，需标记以便用户重试。
     */
    @PostConstruct
    public void recoverStuckTasks() {
        List<OutfitPlan> stuckPlans = lambdaQuery()
                .eq(OutfitPlan::getStatus, "processing")
                .list();
        if (stuckPlans.isEmpty()) return;
        log.warn("[启动恢复] 发现 {} 个卡死的 processing 任务，标记为 failed", stuckPlans.size());
        for (OutfitPlan plan : stuckPlans) {
            plan.setStatus("failed");
            plan.setErrorMsg("服务重启，任务中断");
            plan.setUpdatedAt(new Date());
            updateById(plan);
        }
    }

    @Override
    public Page<OutfitPlan> getPlanPage(Long userId, int page, int limit) {
        return lambdaQuery()
                .eq(OutfitPlan::getUserId, userId)
                .orderByDesc(OutfitPlan::getCreatedAt)
                .page(new Page<>(page, limit));
    }

    @Override
    public boolean cancelPlan(Long id, Long userId) {
        // 查询任务，确认归属当前用户且状态为 processing
        OutfitPlan plan = lambdaQuery()
                .eq(OutfitPlan::getId, id)
                .eq(OutfitPlan::getUserId, userId)
                .one();
        if (plan == null || !"processing".equals(plan.getStatus())) {
            return false;
        }
        // 更新数据库状态为 cancelled（流式停止另由 SSE 断开触发，此处为 nginx 不转发 CANCEL 时的兖底）
        plan.setStatus("cancelled");
        plan.setErrorMsg("用户已取消生成");
        plan.setUpdatedAt(new Date());
        updateById(plan);
        log.info("穿搭计划已取消: id={}", id);
        return true;
    }

    @Override
    public boolean deletePlan(Long id, Long userId) {
        // 校验归属：仅能删除本人计划
        OutfitPlan plan = lambdaQuery()
                .eq(OutfitPlan::getId, id)
                .eq(OutfitPlan::getUserId, userId)
                .one();
        if (plan == null) {
            return false;
        }
        // 若计划正在流式生成（processing），删除行后其落库步骤会因记录不存在而静默跳过，无副作用
        removeById(id);
        log.info("穿搭计划已删除: id={}, title={}", id, plan.getTitle());
        return true;
    }

    /**
     * 流式生成穿搭计划，直接通过 SSE 把 AI 输出推给前端（体验与对话接口一致，无需轮询）。
     * 生成过程与最终结果都会落库到 outfit_plan 表：status 由 processing → completed / failed，
     * 因此流式结束后该计划会自动出现在计划列表与历史查看里。
     */
    @Override
    public Flux<ChatEventVO> streamPlan(String type, String prompt, Long userId) {
        long startTime = System.currentTimeMillis();
        StringBuilder fullContent = new StringBuilder();
        AtomicInteger totalTokens = new AtomicInteger(0);

        // 1. 预先创建计划记录（status=processing）；流结束（成功/失败）再更新
        OutfitPlan plan = new OutfitPlan();
        plan.setUserId(userId);
        plan.setType(type);
        plan.setStatus("processing");
        plan.setCreatedAt(new Date());
        plan.setUpdatedAt(new Date());
        save(plan);

        // 2. 并发闸：同一用户串行化模型调用，最多等 15s，抢不到返回繁忙提示避免砸限流端点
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
            log.warn("[计划并发闸] 等待15s未获取到模型调用槽位，返回繁忙提示。userId={}", userId);
            return Flux.just(
                    dataEvent("您上一条请求还在处理中，请稍候片刻再试～"),
                    statsEvent(0, elapsedMs(startTime), plan),
                    stopEvent()
            );
        }

        // 3. 构建上下文与 prompt（复用已有私有方法）
        String wardrobeContext = buildWardrobeContext(userId);
        String userProfileContext = buildUserProfileContext(userId);
        String generatedPrompt = buildPrompt(type, wardrobeContext, userProfileContext, prompt);

        // 4. 流式生成：每片文本包装为 DATA 事件，边生成边累积，结束落库
        Flux<ChatEventVO> dataFlux = chatClient.prompt()
                .user(generatedPrompt)
                .toolContext(Map.of("userId", userId))
                .stream()
                .chatResponse()
                .doOnNext(cr -> Optional.ofNullable(extractTokenCount(cr)).ifPresent(totalTokens::set))
                .map(cr -> Optional.ofNullable(cr.getResult()).map(r -> r.getOutput().getText()).orElse(null))
                .filter(StrUtil::isNotBlank)
                .doOnNext(fullContent::append)
                .map(OutfitPlanServiceImpl::dataEvent)
                .doOnComplete(() -> {
                    plan.setStatus("completed");
                    plan.setContent(fullContent.toString());
                    plan.setTokenUsed(totalTokens.get());
                    // AI 生成简短标题
                    plan.setTitle(generateTitle(fullContent.toString()));
                    plan.setUpdatedAt(new Date());
                    updateById(plan);
                    log.info("穿搭计划流式生成成功: id={}, type={}, title={}", plan.getId(), plan.getType(), plan.getTitle());
                })
                .onErrorResume(error -> {
                    String errMsg = error.getMessage() != null ? error.getMessage() : "";
                    plan.setStatus("failed");
                    plan.setErrorMsg(errMsg);
                    plan.setUpdatedAt(new Date());
                    updateById(plan);
                    log.error("穿搭计划流式生成失败: id={}, msg={}", plan.getId(), errMsg, error);
                    if (errMsg.contains("Timeout") || errMsg.contains("timeout")) {
                        return Flux.just(dataEvent("抱歉，AI 顾问思考时间过长，请稍后再试～"));
                    } else if (errMsg.contains("429") || errMsg.contains("Rate limit") || errMsg.contains("Throttling")) {
                        return Flux.just(dataEvent("当前咨询人数较多，AI 顾问忙不过来啦，稍后再试～"));
                    }
                    return Flux.just(dataEvent("AI 顾问遇到了一点问题，请稍后再试～"));
                })
                // 流终止时释放并发闸槽位；若为用户主动停止（断开连接 → CANCEL 信号），
                // 把计划状态由 processing 置为 cancelled，否则会一直卡在"生成中"
                .doFinally(sig -> {
                    userSlot.release();
                    if (sig == SignalType.CANCEL) {
                        OutfitPlan current = getById(plan.getId());
                        if (current != null
                                && ("processing".equals(current.getStatus())
                                    || "completed".equals(current.getStatus()))) {
                            current.setStatus("cancelled");
                            current.setErrorMsg("用户已停止生成");
                            current.setUpdatedAt(new Date());
                            updateById(current);
                            log.info("穿搭计划被用户停止，标记 cancelled: id={}", plan.getId());
                        }
                    }
                });

        // 5. 结束追加 PARAM(统计，含 planId) 事件 + STOP 事件（defer 保证读到最终累计值）
        Flux<ChatEventVO> tailFlux = Flux.defer(() -> Flux.just(
                statsEvent(totalTokens.get(), elapsedMs(startTime), plan),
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

    /** 参数事件：token 数、耗时统计；附带 planId 便于前端定位落库记录 */
    private static ChatEventVO statsEvent(int tokenCount, long durationMs, OutfitPlan plan) {
        Map<String, Object> data = new HashMap<>();
        data.put("tokenCount", tokenCount);
        data.put("durationMs", durationMs);
        if (plan != null) {
            data.put("planId", plan.getId());
        }
        return ChatEventVO.builder()
                .eventType(ChatEventTypeEnum.PARAM.getValue())
                .eventData(data)
                .build();
    }

    /** 停止事件：通知前端本轮生成结束 */
    private static ChatEventVO stopEvent() {
        return ChatEventVO.builder()
                .eventType(ChatEventTypeEnum.STOP.getValue())
                .eventData("[DONE]")
                .build();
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
     * 根据方案内容生成简短标题（同步调用 AI，控制在 20 字以内）
     */
    private String generateTitle(String content) {
        try {
            String titlePrompt = "请根据以下穿搭方案内容，生成一个简短的中文标题（不超过15个字，不要加引号或标点，直接输出标题文字）：\n\n" + content.substring(0, Math.min(content.length(), 800));
            String title = chatClient.prompt()
                    .user(titlePrompt)
                    .call()
                    .content();
            if (StrUtil.isNotBlank(title)) {
                // 去除可能的引号、换行等
                title = title.trim().replaceAll("[\"\u201c\u201d\u300a\u300b\n\r]", "");
                if (title.length() > 30) title = title.substring(0, 30);
                return title;
            }
        } catch (Exception e) {
            log.warn("生成计划标题失败，使用默认标题: {}", e.getMessage());
        }
        return "穿搭方案";
    }

    /**
     * 构建用户衣柜上下文
     */
    private String buildWardrobeContext(Long userId) {
        List<Clothes> clothes = clothesService.lambdaQuery()
                .eq(Clothes::getUserId, userId)
                .list();

        if (clothes.isEmpty()) return "用户衣柜暂无数据，请添加衣物。";

        String wardrobeList = clothes.stream()
                .map(c -> {
                    StringBuilder sb = new StringBuilder();
                    sb.append("- ").append(c.getName());
                    if (c.getCategory() != null) sb.append("(").append(c.getCategory()).append(")");
                    if (c.getColor() != null) sb.append(" 颜色:").append(c.getColor());
                    if (c.getSeason() != null) sb.append(" 季节:").append(c.getSeason());
                    if (c.getImage() != null) sb.append(" 图片:").append(c.getImage());
                    return sb.toString();
                })
                .collect(Collectors.joining("\n"));

        return "用户衣柜共 " + clothes.size() + " 件衣物：\n" + wardrobeList;
    }

    /**
     * 构建用户个人信息上下文（确定性注入，不依赖模型主动调用 userProfileFunction）
     */
    private String buildUserProfileContext(Long userId) {
        if (userId == null) return "";
        try {
            User user = userService.getById(userId);
            return AiTools.formatUserProfile(user);
        } catch (Exception e) {
            log.warn("查询用户个人信息失败，跳过: {}", e.getMessage());
            return "";
        }
    }

    /**
     * 根据方案类型构建 prompt
     */
    private String buildPrompt(String type, String wardrobeContext, String userProfileContext, String prompt) {
        String typeDesc;
        switch (type) {
            case "week_plan":
                typeDesc = "请生成一份七日穿搭计划表，每天一套完整搭配方案，包含上衣、下装、鞋子、配饰。";
                break;
            case "daily":
                typeDesc = "请为今天推荐一套完整的穿搭方案，包含上衣、下装、鞋子、配饰，并说明搭配理由。";
                break;
            case "date":
                typeDesc = "请推荐一套精致的约会穿搭方案，注重细节和整体氛围感，并说明搭配理由。";
                break;
            case "custom":
            default:
                typeDesc = "请根据用户衣柜生成一份个性化的穿搭方案建议，包含多套搭配组合。";
                break;
        }

        // 用户自定义提问：作为额外需求/问题拼入 prompt，让 AI 据此作答
        // 转义 %，避免用户输入（如"100%棉"）被 String.format 当成格式符导致异常
        String promptSection = StrUtil.isNotBlank(prompt)
                ? "\n\n用户的额外需求 / 提问：" + prompt.replace("%", "%%")
                : "";

        return String.format(
                "你是一位专业的穿搭顾问。%s%s\n\n" +
                "参考以下用户个人信息（用于贴合其身材特征与穿衣偏好）：\n%s\n\n" +
                "参考以下用户衣柜信息：\n%s\n\n" +
                "要求：\n" +
                "1. 使用 Markdown 格式输出，结构清晰\n" +
                "2. 每套搭配具体指明衣物名称\n" +
                "3. 说明搭配理由和适用场景，并结合用户的身材与偏好给出针对性建议\n" +
                "4. 如果衣柜衣物不足，可建议补充购买方向\n" +
                "5. 推荐衣柜中的具体衣物时，使用 ![衣物名](图片URL) 格式展示图片",
                typeDesc, promptSection, userProfileContext, wardrobeContext
        );
    }
}
