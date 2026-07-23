package com.smartfitout.controller.ai;

import com.smartfitout.aiservice.AiCareService;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * AI 衣物保养建议接口
 * - GET  /ai/care/{clothesId}  查询已落库的保养建议（hasAdvice + advice）
 * - POST /ai/care/save         生成完成后落库保存（幂等覆盖）
 */
@RestController
@RequestMapping("/ai/care")
@Slf4j
@RequiredArgsConstructor
public class AiCareController {

    private final AiCareService aiCareService;

    /**
     * 查询衣物已有的 AI 保养建议。
     * 前端点击「保养」时先调用本接口；hasAdvice=true 则直接展示，无需重新生成。
     */
    @GetMapping(value = "/{clothesId}", produces = "application/json;charset=UTF-8")
    public Result getCareAdvice(@PathVariable Long clothesId) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("未登录");
        }
        return aiCareService.getCareAdvice(clothesId, userId);
    }

    /**
     * 落库保存 AI 保养建议（生成完成后由前端调用）。
     * 幂等覆盖：同一衣物再次保存会覆盖上一次建议。
     */
    @PostMapping(value = "/save", produces = "application/json;charset=UTF-8")
    public Result saveCareAdvice(@RequestBody Map<String, Object> body) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("未登录");
        }
        Object idObj = body.get("clothesId");
        Object contentObj = body.get("content");
        if (!(idObj instanceof Number) || !(contentObj instanceof String)) {
            return Result.fail("参数缺失");
        }
        Long clothesId = ((Number) idObj).longValue();
        String content = ((String) contentObj).trim();
        if (content.isEmpty()) {
            return Result.fail("保养内容为空");
        }
        return aiCareService.saveCareAdvice(clothesId, content, userId);
    }
}
