package com.smartfitout.aiservice.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.mapper.OutfitPlanMapper;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.service.ClothesService;
import com.smartfitout.aiservice.OutfitPlanService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutfitPlanServiceImpl extends ServiceImpl<OutfitPlanMapper, OutfitPlan>
        implements OutfitPlanService {

    private final ChatClient chatClient;
    private final ClothesService clothesService;

    /** 正在执行的异步任务，key=taskId */
    private final ConcurrentHashMap<String, CompletableFuture<?>> runningTasks = new ConcurrentHashMap<>();

    /**
     * 启动恢复：服务重启后，将所有 DB 中仍为 processing 状态的任务标记为 failed。
     * 因为 runningTasks 是 JVM 内存，重启后丢失，这些任务实际已中断无法完成。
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
    public OutfitPlan createPlan(String type, Long userId, String retryTaskId) {
        // 重新生成：将旧任务标记为 cancelled（仅当旧任务存在且属于当前用户）
        if (retryTaskId != null && !retryTaskId.isEmpty()) {
            OutfitPlan oldPlan = lambdaQuery()
                    .eq(OutfitPlan::getTaskId, retryTaskId)
                    .eq(OutfitPlan::getUserId, userId)
                    .one();
            if (oldPlan != null && "processing".equals(oldPlan.getStatus())) {
                // 旧任务还在生成中，先取消
                CompletableFuture<?> oldFuture = runningTasks.remove(retryTaskId);
                if (oldFuture != null) oldFuture.cancel(true);
                oldPlan.setStatus("cancelled");
                oldPlan.setErrorMsg("用户重新生成，旧任务已取消");
                oldPlan.setUpdatedAt(new Date());
                updateById(oldPlan);
            }
        }

        // 创建任务记录
        OutfitPlan plan = new OutfitPlan();
        plan.setTaskId(UUID.randomUUID().toString());
        plan.setUserId(userId);
        plan.setType(type);
        plan.setStatus("processing");
        plan.setCreatedAt(new Date());
        plan.setUpdatedAt(new Date());
        save(plan);

        // 异步执行 AI 生成任务，保存 Future 引用以支持取消
        CompletableFuture<Void> future = CompletableFuture.runAsync(() -> generatePlan(plan));
        runningTasks.put(plan.getTaskId(), future);

        return plan;
    }

    @Override
    public OutfitPlan getTaskStatus(String taskId) {
        return lambdaQuery()
                .eq(OutfitPlan::getTaskId, taskId)
                .eq(OutfitPlan::getUserId, UserContext.getUserId())
                .one();
    }

    @Override
    public Page<OutfitPlan> getPlanPage(Long userId, int page, int limit) {
        return lambdaQuery()
                .eq(OutfitPlan::getUserId, userId)
                .orderByDesc(OutfitPlan::getCreatedAt)
                .page(new Page<>(page, limit));
    }

    @Override
    public boolean cancelPlan(String taskId, Long userId) {
        // 查询任务，确认归属当前用户且状态为 processing
        OutfitPlan plan = lambdaQuery()
                .eq(OutfitPlan::getTaskId, taskId)
                .eq(OutfitPlan::getUserId, userId)
                .one();
        if (plan == null || !"processing".equals(plan.getStatus())) {
            return false;
        }
        // 中断异步线程
        CompletableFuture<?> future = runningTasks.remove(taskId);
        if (future != null) {
            future.cancel(true);
        }
        // 更新数据库状态为 cancelled
        plan.setStatus("cancelled");
        plan.setErrorMsg("用户已取消生成");
        plan.setUpdatedAt(new Date());
        updateById(plan);
        log.info("穿搭计划已取消: taskId={}", taskId);
        return true;
    }

    /**
     * 异步执行 AI 生成穿搭计划
     */
    private void generatePlan(OutfitPlan plan) {
        try {
            // 获取用户衣柜摘要
            String wardrobeContext = buildWardrobeContext(plan.getUserId());

            // 根据类型构建 prompt
            String prompt = buildPrompt(plan.getType(), wardrobeContext);

            // 调用 AI 生成完整方案
            ChatResponse response = chatClient.prompt()
                    .user(prompt)
                    .call()
                    .chatResponse();

            // 生成完成后，检查是否已被用户取消
            OutfitPlan current = getById(plan.getId());
            if (current != null && "cancelled".equals(current.getStatus())) {
                log.info("任务已被取消，跳过写入结果: taskId={}", plan.getTaskId());
                return;
            }

            String content = response.getResult().getOutput().getText();
            int tokenUsed = 0;
            if (response.getMetadata() != null && response.getMetadata().getUsage() != null) {
                tokenUsed = (int) response.getMetadata().getUsage().getTotalTokens();
            }

            // 更新任务状态
            plan.setStatus("completed");
            plan.setContent(content);
            plan.setTokenUsed(tokenUsed);
            plan.setUpdatedAt(new Date());
            updateById(plan);

            log.info("穿搭计划生成成功: taskId={}, type={}", plan.getTaskId(), plan.getType());
        } catch (Exception e) {
            // 如果是取消导致的中断，不覆盖 cancelled 状态
            OutfitPlan current = getById(plan.getId());
            if (current != null && "cancelled".equals(current.getStatus())) {
                log.info("任务已被取消，跳过异常处理: taskId={}", plan.getTaskId());
                return;
            }
            log.error("穿搭计划生成失败: taskId={}", plan.getTaskId(), e);
            plan.setStatus("failed");
            plan.setErrorMsg(e.getMessage());
            plan.setUpdatedAt(new Date());
            updateById(plan);
        } finally {
            runningTasks.remove(plan.getTaskId());
        }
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
     * 根据方案类型构建 prompt
     */
    private String buildPrompt(String type, String wardrobeContext) {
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

        return String.format(
                "你是一位专业的穿搭顾问。%s\n\n" +
                "参考以下用户衣柜信息：\n%s\n\n" +
                "要求：\n" +
                "1. 使用 Markdown 格式输出，结构清晰\n" +
                "2. 每套搭配具体指明衣物名称\n" +
                "3. 说明搭配理由和适用场景\n" +
                "4. 如果衣柜衣物不足，可建议补充购买方向\n" +
                "5. 推荐衣柜中的具体衣物时，使用 ![衣物名](图片URL) 格式展示图片",
                typeDesc, wardrobeContext
        );
    }
}
