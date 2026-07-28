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
 * 内容管理表
 * @TableName content
 */
@TableName(value ="content",autoResultMap = true)
@Data
public class Content implements Serializable {
    /**
     * 内容ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 标题
     */
    private String title;

    /**
     * 分类：个人分享 / AI推荐 等
     */
    private String category;

    /**
     * 封面图片URL
     */
    private String cover;

    /**
     * 标签（JSON数组）：["春夏","通勤"]
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tags;

    /**
     * 作者（展示用昵称）
     */
    private String author;

    /**
     * 发布者用户ID（归属判断依据）
     */
    private Long userId;

    /**
     * 摘要
     */
    private String summary;

    /**
     * 正文内容（支持Markdown）
     */
    private String content;

    /**
     * 状态：published-已发布 / archived-已下架
     */
    private String status;

    /**
     * 阅读量
     */
    private Integer views;

    /**
     * 点赞数
     */
    private Integer likes;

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