package com.smartfitout.service.impl;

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
                .list()
                .stream()
                .map(AiChatHistory::getUserId)
                .distinct()
                .count();

        // 5. 最近7天每天新增用户数（索引0=7天前，索引6=今天）
        List<Long> weeklyNewUsers = new ArrayList<>(7);
        for (int i = 6; i >= 0; i--) {
            LocalDate day = LocalDate.now().minusDays(i);
            LocalDateTime dayStart = day.atStartOfDay();
            LocalDateTime dayEnd = day.plusDays(1).atStartOfDay();
            long count = userService.lambdaQuery()
                    .ge(User::getCreatedAt, dayStart)
                    .lt(User::getCreatedAt, dayEnd)
                    .count();
            weeklyNewUsers.add(count);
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
