package com.smartfitout.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.pojo.vo.PlanVO;

/**
 * 穿搭计划任务服务
 */
public interface OutfitPlanService extends IService<OutfitPlan> {

    /** 创建（或重新生成）穿搭计划，立即返回 taskId，内容异步生成 */
    String createPlan(String type, String retryTaskId, Long userId);

    /** 按 taskId 查询任务（仅本人） */
    OutfitPlan getByTaskId(String taskId, Long userId);

    /** 分页列表（仅本人，按时间倒序） */
    PageDTO<PlanVO> listPlans(int page, int limit, Long userId);
}
