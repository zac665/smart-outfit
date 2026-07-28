package com.smartfitout.controller.ai;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfitout.common.enums.ChatEventTypeEnum;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.pojo.vo.ChatEventVO;
import com.smartfitout.aiservice.OutfitPlanService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

/**
 * 穿搭计划任务接口
 * POST /ai/plan/stream    流式生成（推荐，与对话接口体验一致，SSE 直出，无需轮询）
 * GET  /ai/plan/list       分页列表
 * POST /ai/plan/cancel     取消（停止）正在生成的任务（前端"停止生成"按钮依赖此接口）
 * DELETE /ai/plan/{id}     删除指定计划（仅限本人）
 */
@RestController
@RequestMapping("/ai/plan")
@Slf4j
@RequiredArgsConstructor
public class AiPlanController {

    private final OutfitPlanService outfitPlanService;

    /**
     * 流式生成穿搭计划（推荐）
     * 与对话接口体验一致：直接通过 SSE 把 AI 输出逐片推给前端，不再需要前端轮询。
     * 事件顺序：DATA(文本片段) → PARAM(统计，含 planId) → STOP([DONE])
     * 前端用解析对话流的那套逻辑即可复用。
     * Body: { "type": "week_plan|daily|date|custom", "prompt": "用户自定义提问（仅 custom 类型）" }
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ChatEventVO> streamPlan(@RequestBody Map<String, String> body) {
        try {
            String type = body.getOrDefault("type", "week_plan");
            String prompt = body.get("prompt");
            Long userId = UserContext.getUserId();
            return outfitPlanService.streamPlan(type, prompt, userId);
        } catch (Exception e) {
            log.error("流式生成穿搭计划失败", e);
            return Flux.just(
                    ChatEventVO.builder()
                            .eventType(ChatEventTypeEnum.DATA.getValue())
                            .eventData("生成计划时出现问题，请稍后再试～")
                            .build(),
                    ChatEventVO.builder()
                            .eventType(ChatEventTypeEnum.STOP.getValue())
                            .eventData("[DONE]")
                            .build()
            );
        }
    }

    /**
     * 取消（停止）正在生成的穿搭计划任务
     * Body: { "id": 123 }
     */
    @PostMapping("/cancel")
    public Result cancelPlan(@RequestBody Map<String, Object> body) {
        try {
            Object idObj = body.get("id");
            Long userId = UserContext.getUserId();
            if (idObj == null) {
                return Result.fail("id 不能为空");
            }
            Long id = Long.valueOf(idObj.toString());
            boolean ok = outfitPlanService.cancelPlan(id, userId);
            return ok ? Result.ok() : Result.fail("任务不存在或已结束");
        } catch (Exception e) {
            log.error("取消穿搭计划失败", e);
            return Result.fail("取消失败: " + e.getMessage());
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

    /**
     * 删除穿搭计划（仅限本人）
     * 路径参数 id 为 outfit_plan 主键
     */
    @DeleteMapping("/{id}")
    public Result deletePlan(@PathVariable Long id) {
        try {
            Long userId = UserContext.getUserId();
            boolean ok = outfitPlanService.deletePlan(id, userId);
            return ok ? Result.ok() : Result.fail("计划不存在或无权删除");
        } catch (Exception e) {
            log.error("删除穿搭计划失败", e);
            return Result.fail("删除失败: " + e.getMessage());
        }
    }

    /**
     * 批量删除穿搭计划（仅限本人）
     * Body: [1, 2, 3]
     */
    @DeleteMapping("/batch")
    public Result batchDeletePlan(@RequestBody List<Long> ids) {
        try {
            Long userId = UserContext.getUserId();
            if (ids == null || ids.isEmpty()) {
                return Result.fail("请选择要删除的计划");
            }
            if (ids.size() > 100) {
                return Result.fail("单次最多删除100条");
            }
            boolean ok = outfitPlanService.remove(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<com.smartfitout.pojo.entity.OutfitPlan>()
                            .in(com.smartfitout.pojo.entity.OutfitPlan::getId, ids)
                            .eq(com.smartfitout.pojo.entity.OutfitPlan::getUserId, userId)
            );
            return ok ? Result.ok("删除成功") : Result.fail("未找到可删除的计划");
        } catch (Exception e) {
            log.error("批量删除穿搭计划失败", e);
            return Result.fail("删除失败");
        }
    }
}
