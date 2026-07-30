package com.smartfitout.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 穿搭知识库表
 * @TableName fashion_knowledge
 */
@TableName(value = "fashion_knowledge", autoResultMap = true)
@Data
public class FashionKnowledge implements Serializable {

    /**
     * 知识条目ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 知识分类：色彩理论 / 体型指南 / 场景着装 / 面料保养 / 搭配技巧 / 流行趋势
     */
    private String category;

    /**
     * 知识标题
     */
    private String title;

    /**
     * 知识内容
     */
    private String content;

    /**
     * 关键词列表（JSON数组）
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> keywords;

    /**
     * 状态：active-启用 / disabled-禁用
     */
    private String status;

    /**
     * 排序值（越小越靠前）
     */
    private Integer sort;

    /**
     * 创建时间
     */
    private LocalDateTime createdAt;

    /**
     * 更新时间
     */
    private LocalDateTime updatedAt;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;
}
