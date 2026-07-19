package com.smartfitout.pojo.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
public class ContentVO {
    private Long id;
    private String cover;
    private String category;
    private String author;
    private String status;
    private String title;
    private List<String> tags;
    private String summary;
    private String content;
    private Integer views;
    private Integer likes;
    private Boolean liked;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
