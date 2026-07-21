package com.smartfitout.pojo.dto;

import lombok.Data;

import java.util.List;

@Data
public class ChatMemoryDTO {
    private String message;
    private String conversationId;
    /** 可选：指定参考的衣物ID列表（手动选择） */
    private List<Long> clothesIds;
}
