package com.smartfitout.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smartfitout.common.util.AiUtil;
import com.smartfitout.mapper.ClothesMapper;
import com.smartfitout.mapper.OutfitPlanMapper;
import com.smartfitout.mapper.UserMapper;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.pojo.entity.User;
import com.smartfitout.pojo.vo.PlanVO;
import com.smartfitout.service.OutfitPlanService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * 穿搭计划任务服务实现
 * 创建任务后提交到线程池异步调用大模型生成内容，前端轮询 /ai/plan/{taskId} 获取结果
 *
 * 注意：本类使用显式构造器（而非 @RequiredArgsConstructor），
 * 以确保 @Qualifier("aiTaskExecutor") 正确作用到 Executor 参数
 * （项目可能存在多个 Executor Bean，如 Spring 自带的 applicationTaskExecutor）。
 */
@Slf4j
@Service
public class OutfitPlanServiceImpl extends ServiceImpl<OutfitPlanMapper, OutfitPlan>
        implements OutfitPlanService {

    private final ChatClient chatClient;
    private final AiUtil aiUtil;
    private final ClothesMapper clothesMapper;
    private final UserMapper userMapper;
    private final Executor aiTaskExecutor;

    public OutfitPlanServiceImpl(ChatClient chatClient,
                                 AiUtil aiUtil,
                                 ClothesMapper clothesMapper,
                                 UserMapper userMapper,
                                 @Qualifier("aiTaskExecutor") Executor aiTaskExecutor) {
        this.chatClient = chatClient;
        this.aiUtil = aiUtil;
        this.clothesMapper = clothesMapper;
        this.userMapper = userMapper;
        this.aiTaskExecutor = aiTaskExecutor;
    }

    @Override
    public String createPlan(String type, String retryTaskId, Long userId) {
        OutfitPlan plan;
        // 重新生成：复用原任务记录
        if (StringUtils.hasText(retryTaskId)) {
            plan = getBaseMapper().selectOne(
                    new QueryWrapper<OutfitPlan>().eq("task_id", retryTaskId).eq("user_id", userId));
            if (plan != null) {
                plan.setStatus("processing");
                plan.setContent(null);
                plan.setErrorMsg(null);
                plan.setUpdatedAt(new Date());
                getBaseMapper().updateById(plan);
                generateAsync(plan);
                return plan.getTaskId();
            }
        }
        // 新建任务
        plan = new OutfitPlan();
        plan.setUserId(userId);
        plan.setTaskId(UUID.randomUUID().toString().replace("-", ""));
        plan.setType(type);
        plan.setStatus("processing");
        plan.setCreatedAt(new Date());
        plan.setUpdatedAt(new Date());
        getBaseMapper().insert(plan);
        generateAsync(plan);
        return plan.getTaskId();
    }

    @Override
    public OutfitPlan getByTaskId(String taskId, Long userId) {
        return getBaseMapper().selectOne(
                new QueryWrapper<OutfitPlan>().eq("task_id", taskId).eq("user_id", userId));
    }

    @Override
    public PageDTO<PlanVO> listPlans(int page, int limit, Long userId) {
        Page<OutfitPlan> mpPage = Page.of(page, limit);
        getBaseMapper().selectPage(mpPage,
                new QueryWrapper<OutfitPlan>().eq("user_id", userId).orderByDesc("created_at"));

        List<PlanVO> vos = new ArrayList<>();
        for (OutfitPlan p : mpPage.getRecords()) {
            PlanVO v = new PlanVO();
            v.setTaskId(p.getTaskId());
            v.setType(p.getType());
            v.setStatus(p.getStatus());
            v.setContent(p.getContent());
            v.setErrorMsg(p.getErrorMsg());
            v.setCreateTime(p.getCreatedAt());
            vos.add(v);
        }
        PageDTO<PlanVO> dto = new PageDTO<>();
        dto.setTotal(mpPage.getTotal());
        dto.setPages(mpPage.getPages());
        dto.setList(vos);
        return dto;
    }

    /** 异步生成穿搭方案内容 */
    private void generateAsync(OutfitPlan plan) {
        CompletableFuture.runAsync(() -> {
            try {
                User user = userMapper.selectById(plan.getUserId());
                List<Clothes> clothes = clothesMapper.selectList(
                        new QueryWrapper<Clothes>().eq("user_id", plan.getUserId()));
                String context = aiUtil.buildRagContext(clothes, user);
                String prompt = aiUtil.buildPlanPrompt(plan.getType(), context);
                String content = chatClient.prompt()
                        .system(aiUtil.buildSystemPrompt())
                        .user(prompt)
                        .call()
                        .content();

                plan.setContent(content);
                plan.setStatus("completed");
                plan.setTokenUsed(Math.max(1, content == null ? 0 : content.length()));
                plan.setUpdatedAt(new Date());
                getBaseMapper().updateById(plan);
            } catch (Exception e) {
                log.error("穿搭计划生成失败 taskId={}", plan.getTaskId(), e);
                plan.setStatus("failed");
                plan.setErrorMsg(e.getMessage());
                plan.setUpdatedAt(new Date());
                getBaseMapper().updateById(plan);
            }
        }, aiTaskExecutor);
    }
}
