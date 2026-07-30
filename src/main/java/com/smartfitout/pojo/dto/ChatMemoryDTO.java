package com.smartfitout.pojo.dto;

import lombok.Data;

import java.util.List;

@Data
public class ChatMemoryDTO {
    private String message;
    private String conversationId;
    /** 可选：指定参考的衣物ID列表（手动选择） */
    private List<Long> clothesIds;
    /** 是否启用对话记忆（默认true）；保养建议等一次性请求可设为false减少token消耗 */
    private Boolean useMemory;
}
