package com.smartfitout.pojo.dto;

import lombok.Data;

import java.util.List;

@Data
public class ChatMemoryDTO {
    private String message;
    private String conversationId;
    /** 是否启用 RAG 检索（自动从衣柜向量检索相关衣物） */
    private Boolean useRag;
    /** 可选：指定参考的衣物ID列表（手动选择） */
    private List<Long> clothesIds;
}
