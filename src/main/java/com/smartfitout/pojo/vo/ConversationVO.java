package com.smartfitout.pojo.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * 对话会话摘要 VO
 * 供前端对话列表展示：会话ID、标题（取首条用户消息）、最后活跃时间、消息条数
 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ConversationVO {

    /** 会话ID */
    private String conversationId;

    /** 会话标题（取首条用户消息前20字） */
    private String title;

    /** 最后一条消息时间 */
    private Date lastMessageTime;

    /** 该会话的消息对数（一问一答算1对） */
    private Integer messageCount;
}
