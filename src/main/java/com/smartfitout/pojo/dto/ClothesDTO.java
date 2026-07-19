package com.smartfitout.pojo.dto;

import lombok.Data;

@Data
public class ClothesDTO extends PageQuery {
    private String category;
    private String season;
    private String status;
    private String keyword;

    public String buildCacheSuffix() {
        return "页码"+getPage()
                +":每页数量"+getLimit()
                +":分类" + category
                + ":季节" + season
                + ":状态" + status
                + ":名称" + keyword;
    }
}
