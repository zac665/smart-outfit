package com.smartfitout.controller.ai;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.mapper.AiChatHistoryMapper;
import com.smartfitout.mapper.ClothesMapper;
import com.smartfitout.mapper.OutfitPlanMapper;
import com.smartfitout.mapper.UserMapper;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.entity.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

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

    private final UserMapper userMapper;
    private final ClothesMapper clothesMapper;
    private final OutfitPlanMapper outfitPlanMapper;
    private final AiChatHistoryMapper aiChatHistoryMapper;

    @GetMapping
    public Result getStats() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        // 管理员权限校验
        User user = userMapper.selectById(userId);
        if (user == null || !"admin".equals(user.getRole())) {
            return Result.fail(403, "无权限访问");
        }

        long totalUsers = userMapper.selectCount(null);
        long totalClothes = clothesMapper.selectCount(null);
        long totalPlans = outfitPlanMapper.selectCount(null);

        Date sevenDaysAgo = toDate(LocalDateTime.now().minusDays(7));
        // 近7天活跃用户（有对话记录去重）
        int activeUsers = aiChatHistoryMapper.selectList(
                new QueryWrapper<AiChatHistory>().select("DISTINCT user_id").ge("created_at", sevenDaysAgo)
        ).size();

        // 今日调用次数 & token 消耗
        Date todayStart = toDate(LocalDate.now().atStartOfDay());
        long todayCalls = aiChatHistoryMapper.selectCount(
                new QueryWrapper<AiChatHistory>().ge("created_at", todayStart));
        List<AiChatHistory> todayList = aiChatHistoryMapper.selectList(
                new QueryWrapper<AiChatHistory>().select("token_count").ge("created_at", todayStart));
        int todayToken = todayList.stream()
                .mapToInt(h -> h.getTokenCount() == null ? 0 : h.getTokenCount())
                .sum();

        // 近7天每日新增用户（从 6 天前到今天）
        List<Integer> weeklyNewUsers = new ArrayList<>();
        for (int i = 6; i >= 0; i--) {
            LocalDate day = LocalDate.now().minusDays(i);
            Date start = toDate(day.atStartOfDay());
            Date end = toDate(day.plusDays(1).atStartOfDay());
            weeklyNewUsers.add((int) (long) userMapper.selectCount(
                    new QueryWrapper<User>().ge("created_at", start).lt("created_at", end)));
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("totalUsers", totalUsers);
        data.put("totalClothes", totalClothes);
        data.put("totalPlans", totalPlans);
        data.put("activeUsers", activeUsers);
        data.put("todayCalls", todayCalls);
        data.put("todayToken", todayToken);
        data.put("weeklyNewUsers", weeklyNewUsers);
        return Result.ok(data);
    }

    private Date toDate(LocalDateTime ldt) {
        return Date.from(ldt.atZone(ZoneId.systemDefault()).toInstant());
    }
}
