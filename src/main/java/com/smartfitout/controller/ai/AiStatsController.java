package com.smartfitout.controller.ai;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员 AI 调用数据统计看板
 * 端点：GET /ai/stats
 * 返回：用户总数 / 衣物总数 / 方案总数 / 活跃用户 / 今日调用 / 今日 token / 近7天新增用户
 */
@RestController
@RequestMapping("/ai/stats")
@Slf4j
@RequiredArgsConstructor
public class AiStatsController {

}
