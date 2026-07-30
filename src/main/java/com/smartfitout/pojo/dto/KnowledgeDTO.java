package com.smartfitout.pojo.dto;

import lombok.Data;

import java.util.List;

@Data
public class KnowledgeDTO extends PageQuery {
    private Long id;
    private String category;
    private String title;
    private String content;
    private List<String> keywords;
    private String status;
    private Integer sort;

    public String buildKey() {
        return "页码" + getPage()
                + ":每页数量" + getLimit()
                + ":分类" + category
                + ":标题" + title
                + ":状态" + status;
    }
}
