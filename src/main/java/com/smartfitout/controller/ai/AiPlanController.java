package com.smartfitout.controller.ai;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.service.OutfitPlanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 穿搭计划任务接口
 * POST /ai/plan/create      创建（或重新生成）异步任务
 * GET  /ai/plan/{taskId}    查询任务状态与内容（前端轮询）
 * GET  /ai/plan/list        分页列表
 */
@RestController
@RequestMapping("/ai/plan")
@Slf4j
@RequiredArgsConstructor
public class AiPlanController {

    private final OutfitPlanService outfitPlanService;

    /**
     * 创建穿搭计划异步任务
     * Body: { "type": "week_plan|daily|date|custom" }
     */
    @PostMapping("/create")
    public Result<OutfitPlan> createPlan(@RequestBody Map<String, String> body) {
        try {
            String type = body.getOrDefault("type", "week_plan");
            Long userId = UserContext.getUserId();
            OutfitPlan plan = outfitPlanService.createPlan(type, userId);
            return Result.ok(plan);
        } catch (Exception e) {
            log.error("创建穿搭计划失败", e);
            return Result.fail("创建失败: " + e.getMessage());
        }
    }

    /**
     * 查询任务状态（前端轮询）
     */
    @GetMapping("/{taskId}")
    public Result<OutfitPlan> getTaskStatus(@PathVariable String taskId) {
        try {
            OutfitPlan plan = outfitPlanService.getTaskStatus(taskId);
            if (plan == null) {
                return Result.fail("任务不存在");
            }
            return Result.ok(plan);
        } catch (Exception e) {
            log.error("查询任务状态失败", e);
            return Result.fail("查询失败");
        }
    }

    /**
     * 分页查询当前用户的穿搭计划列表
     */
    @GetMapping("/list")
    public Result<Page<OutfitPlan>> getPlanList(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int limit) {
        try {
            Long userId = UserContext.getUserId();
            Page<OutfitPlan> result = outfitPlanService.getPlanPage(userId, page, limit);
            return Result.ok(result);
        } catch (Exception e) {
            log.error("查询计划列表失败", e);
            return Result.fail("查询失败");
        }
    }
}
