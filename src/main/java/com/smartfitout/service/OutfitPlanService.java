package com.smartfitout.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.smartfitout.pojo.entity.OutfitPlan;

/**
 * 穿搭计划任务服务
 */
public interface OutfitPlanService extends IService<OutfitPlan> {

    /**
     * 创建异步穿搭计划任务
     * @param type 方案类型：week_plan / daily / date / custom
     * @param userId 用户ID
     * @return 任务实体（含 taskId）
     */
    OutfitPlan createPlan(String type, Long userId);

    /**
     * 查询任务状态与内容
     * @param taskId 异步任务ID
     * @return 任务实体
     */
    OutfitPlan getTaskStatus(String taskId);

    /**
     * 分页查询当前用户的计划列表
     * @param userId 用户ID
     * @param page 页码
     * @param limit 每页条数
     * @return 分页结果
     */
    Page<OutfitPlan> getPlanPage(Long userId, int page, int limit);
}
