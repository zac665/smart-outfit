package com.smartfitout.controller.admin;

import com.smartfitout.common.result.Result;
import com.smartfitout.service.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 统计看板接口
 * 供管理员后台 AiStats.vue 页面调用
 * GET /admin/stats → 返回用户/衣物/方案总数 + 活跃用户 + 最近7天新增用户趋势
 */
@RestController
@RequestMapping("/admin/stats")
@Slf4j
@RequiredArgsConstructor
public class StatsController {

    private final StatsService statsService;

    /**
     * 获取统计信息
     */
    @GetMapping
    public Result getStats() {
        return statsService.getStats();
    }
}
