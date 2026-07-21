package com.smartfitout.pojo.dto;

import lombok.Data;

@Data
public class ChatMessageDTO {
    private String role;//"user" or "assistant"(AI)
    private String content;//消息内容
}
