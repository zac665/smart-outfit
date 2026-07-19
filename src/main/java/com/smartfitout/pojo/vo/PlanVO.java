package com.smartfitout.pojo.vo;

import lombok.Data;

import java.util.Date;

/**
 * 穿搭计划列表 VO
 * 字段命名对齐前端 OutfitPlan.vue（createTime 而非 createdAt）
 */
@Data
public class PlanVO {
    private String taskId;
    private String type;
    private String status;
    private String content;
    private String errorMsg;
    private Date createTime;
}
