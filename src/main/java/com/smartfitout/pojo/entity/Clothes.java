package com.smartfitout.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

/**
 * 衣物表
 * @TableName clothes
 * 确保查询结果能正确反序列化
 */
@TableName(value ="clothes",autoResultMap = true)
@Data
public class Clothes implements Serializable {
    /**
     * 衣物ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属用户ID
     */
    private Long userId;

    /**
     * 衣物名称
     */
    private String name;

    /**
     * 分类：上衣/下装/外套/鞋子/配饰/裙装/包袋
     */
    private String category;

    /**
     * 颜色
     */
    private String color;

    /**
     * 适用季节：春季/夏季/秋季/冬季/四季
     */
    private String season;

    /**
     * 材质：如纯棉、丝绸、羊毛
     */
    private String material;


    /**
     * 状态：wearing-在穿 / stored-收纳 / washing-待洗
     */
    private String status;

    /**
     * 衣物图片URL
     */
    private String image;

    /**
     * AI 保养建议（落库复用）：生成后保存，再次查看直接展示，无需重新生成
     */
    private String careAdvice;

    /**
     * 自定义标签（JSON数组）：["百搭","基础款"]
     * 让 MyBatis-Plus 正确处理 JSON 序列化
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tags;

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