package com.smartfitout.pojo.dto;

import lombok.Data;

/**
 * 创建穿搭计划任务请求体
 * type: week_plan(七日) / daily(每日) / date(约会) / custom(自定义)
 * retryTaskId: 重新生成时传入原 taskId（可选）
 */
@Data
public class PlanCreateDTO {
    private String type;
    private String retryTaskId;
}
