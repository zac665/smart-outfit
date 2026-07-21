package com.smartfitout.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * AI 统计看板数据 VO
 * 供管理员后台 AiStats.vue 页面展示
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AiStatsVO {

    /** 用户总数 */
    private Long totalUsers;

    /** 衣物总数 */
    private Long totalClothes;

    /** 穿搭方案总数 */
    private Long totalPlans;

    /** 活跃用户数（最近7天有 AI 对话记录的去重用户数） */
    private Long activeUsers;

    /** 最近7天每天新增用户数（索引0=7天前，索引6=今天） */
    private List<Long> weeklyNewUsers;
}
