package com.smartfitout.controller.ai;

import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.dto.PlanCreateDTO;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.pojo.vo.PlanVO;
import com.smartfitout.service.OutfitPlanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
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

    @PostMapping("/create")
    public Result createPlan(@RequestBody PlanCreateDTO dto) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        if (dto == null || !StringUtils.hasText(dto.getType())) {
            return Result.fail("方案类型不能为空");
        }
        String taskId = outfitPlanService.createPlan(dto.getType(), dto.getRetryTaskId(), userId);
        return Result.ok(Map.of("taskId", taskId));
    }

    @GetMapping("/{taskId}")
    public Result getPlanStatus(@PathVariable String taskId) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        OutfitPlan plan = outfitPlanService.getByTaskId(taskId, userId);
        if (plan == null) {
            return Result.fail("任务不存在");
        }
        return Result.ok(plan);
    }

    @GetMapping("/list")
    public Result listPlans(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "10") Integer limit) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        PageDTO<PlanVO> result = outfitPlanService.listPlans(page, limit, userId);
        return Result.ok(result);
    }
}
