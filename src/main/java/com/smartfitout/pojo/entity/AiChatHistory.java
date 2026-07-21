package com.smartfitout.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * AI对话历史表
 * @TableName ai_chat_history
 */
@TableName(value ="ai_chat_history")
@Data
public class AiChatHistory implements Serializable {
    /**
     * 记录ID
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 对话ID
     */
    @TableField(value = "conversation_id")
    private String conversationId;

    /**
     * 用户发送的消息
     */
    private String message;

    /**
     * AI 回复内容
     */
    private String response;

    /**
     * 是否使用RAG：0-否 / 1-是
     */
    private Integer useRag;

    /**
     * 本次对话消耗的Token数
     */
    private Integer tokenCount;

    /**
     * 使用的AI模型名称
     */
    private String model;

    /**
     * 响应耗时（毫秒）
     */
    private Integer durationMs;

    /**
     * 创建时间
     */
    private Date createdAt;

    @TableField(exist = false)
    private static final long serialVersionUID = 1L;

}