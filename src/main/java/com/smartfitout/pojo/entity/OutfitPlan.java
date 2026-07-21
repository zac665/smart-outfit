package com.smartfitout.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.util.Date;
import lombok.Data;

/**
 * 穿搭计划任务表
 * @TableName outfit_plan
 */
@TableName(value ="outfit_plan")
@Data
public class OutfitPlan implements Serializable {
    /**
     * 计划ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 异步任务ID（UUID）
     */
    private String taskId;

    /**
     * 方案类型：week_plan-七日穿搭 / daily-每日穿搭 / date-约会搭配 / custom-自定义
     */
    private String type;

    /**
     * 状态：processing-生成中 / completed-完成 / failed-失败 / cancelled-已取消
     */
    private String status;

    /**
     * 方案内容（AI生成结果，Markdown格式）
     */
    private String content;

    /**
     * 失败原因
     */
    private String errorMsg;

    /**
     * 消耗的Token总量
     */
    private Integer tokenUsed;

    /**
     * 创建时间
     */
    private Date createdAt;

    /**
     * 更新时间
     */
    private Date updatedAt;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

}