package com.smartfitout.pojo.dto;

import lombok.Data;

@Data
public class TagDTO extends PageQuery{
    private Long id;
    private String name;
    private String groupName;
    private String color;
    private Integer sort;
    private String description;
    private String status;

    public String buildKey() {
        return "页码"+getPage()
                +":每页数量"+getLimit()
                +":名称"+name
                +":组名"+groupName
                +":状态"+status;
    }
}
