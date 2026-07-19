package com.smartfitout.pojo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 点赞消息DTO，用于MQ异步处理
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LikeMessage implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 内容ID
     */
    private Long contentId;

    /**
     * 点赞变化量：+1 表示点赞，-1 表示取消点赞
     */
    private Integer likeChange;
}
