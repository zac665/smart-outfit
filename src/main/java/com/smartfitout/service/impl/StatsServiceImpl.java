package com.smartfitout.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.smartfitout.aiservice.AiChatHistoryService;
import com.smartfitout.aiservice.OutfitPlanService;
import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.entity.User;
import com.smartfitout.pojo.vo.AiStatsVO;
import com.smartfitout.service.*;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

@Service
@AllArgsConstructor
public class StatsServiceImpl implements StatsService {

    private final UserService userService;
    private final ClothesService clothesService;
    private final OutfitPlanService outfitPlanService;
    private final AiChatHistoryService aiChatHistoryService;
    @Override
    public Result getStats() {
        // 1. 用户总数
        long totalUsers = userService.count();

        // 2. 衣物总数
        long totalClothes = clothesService.count();

        // 3. 穿搭方案总数
        long totalPlans = outfitPlanService.count();

        // 4. 活跃用户数：最近7天有 AI 对话记录的去重用户数
        LocalDateTime sevenDaysAgo = LocalDateTime.now().minusDays(7);
        long activeUsers = aiChatHistoryService.lambdaQuery()
                .ge(AiChatHistory::getCreatedAt,
                        Date.from(sevenDaysAgo.atZone(ZoneId.systemDefault()).toInstant()))
                .select(AiChatHistory::getUserId)
                .groupBy(AiChatHistory::getUserId)
                .list()
                .size();

        // 5. 一次查询获取7天每日新增用户数
        List<Map<String, Object>> dailyCounts = userService.listMaps(
                new QueryWrapper<User>()
                        .select("DATE(created_at) as day", "COUNT(*) as cnt")
                        .ge("created_at", LocalDate.now().minusDays(6).atStartOfDay())
                        .groupBy("DATE(created_at)")
        );
        // 构建7天数组，无数据的日期填0
        Map<String, Long> countMap = new java.util.HashMap<>();
        for (Map<String, Object> row : dailyCounts) {
            String day = String.valueOf(row.get("day"));
            Long cnt = ((Number) row.get("cnt")).longValue();
            countMap.put(day, cnt);
        }
        List<Long> weeklyNewUsers = new ArrayList<>(7);
        for (int i = 6; i >= 0; i--) {
            String dayStr = LocalDate.now().minusDays(i).toString();
            weeklyNewUsers.add(countMap.getOrDefault(dayStr, 0L));
        }

        AiStatsVO vo = AiStatsVO.builder()
                .totalUsers(totalUsers)
                .totalClothes(totalClothes)
                .totalPlans(totalPlans)
                .activeUsers(activeUsers)
                .weeklyNewUsers(weeklyNewUsers)
                .build();

        return Result.ok(vo);

    }
}
