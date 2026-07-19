package com.smartfitout.pojo.vo;

import lombok.Data;

import java.time.LocalDate;

@Data
public class TagVO {
    private Long id;
    private String name;
    private String groupName;
    private String color;
    private Integer sort;
    private String status;
    private String description;
    private Integer useCount;
    private LocalDate createdAt;
}
