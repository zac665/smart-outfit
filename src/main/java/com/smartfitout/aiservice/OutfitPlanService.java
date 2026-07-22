package com.smartfitout.aiservice;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.IService;
import com.smartfitout.pojo.entity.OutfitPlan;
import com.smartfitout.pojo.vo.ChatEventVO;
import reactor.core.publisher.Flux;

/**
 * 穿搭计划任务服务
 */
public interface OutfitPlanService extends IService<OutfitPlan> {

    /**
     * 分页查询当前用户的计划列表
     * @param userId 用户ID
     * @param page 页码
     * @param limit 每页条数
     * @return 分页结果
     */
    Page<OutfitPlan> getPlanPage(Long userId, int page, int limit);

    /**
     * 取消正在生成的穿搭计划任务
     * @param taskId 异步任务ID
     * @param userId 用户ID
     * @return 是否取消成功
     */
    boolean cancelPlan(String taskId, Long userId);

    /**
     * 流式生成穿搭计划（SSE，与对话接口体验一致，无需前端轮询）
     * 事件顺序：DATA(文本片段) → PARAM(统计，含 taskId/planId) → STOP([DONE])
     * 生成过程与结果会落库到 outfit_plan 表（status: processing → completed/failed）
     * @param type 方案类型：week_plan / daily / date / custom
     * @param prompt 用户自定义提问内容（仅 custom 类型使用，可为空）
     * @param userId 用户ID
     * @return 事件流
     */
    Flux<ChatEventVO> streamPlan(String type, String prompt, Long userId);

    /**
     * 删除穿搭计划（仅限本人）
     * @param id 计划ID（outfit_plan 主键）
     * @param userId 用户ID
     * @return 是否删除成功（false 表示计划不存在或无权删除）
     */
    boolean deletePlan(Long id, Long userId);
}
