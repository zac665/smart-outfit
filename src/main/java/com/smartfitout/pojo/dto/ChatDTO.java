package com.smartfitout.pojo.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class ChatDTO {
    /** 用户消息 */
    private String message;
    /** 历史对话(多轮上下文),第一二轮可为空 */
    private List<ChatMessageDTO> history;
}
