package com.smartfitout.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class KnowledgeVO {
    private Long id;
    private String category;
    private String title;
    private String content;
    private List<String> keywords;
    private String status;
    private Integer sort;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
