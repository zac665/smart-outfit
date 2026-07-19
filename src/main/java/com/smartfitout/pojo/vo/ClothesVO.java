package com.smartfitout.pojo.vo;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.util.List;

@Data
public class ClothesVO {
    private Long id;
    private String image;
    private String name;
    private String category;
    private String color;
    private String season;
    private String material;
    private String status;
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> tags;
}
