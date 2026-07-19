package com.smartfitout.pojo.dto;

import lombok.Data;

import java.util.List;

@Data
public class ContentDTO extends PageQuery {
    private Long id;
    private String category;
    private List<String> tags;
    private String title;
    private String summary;
    private String content;
    private String cover;
    private String status;
    private String author;


    public String buildKey() {
        return "页码" + getPage()
                + ":每页数量" + getLimit()
                + ":分类" + category
                + ":标签" + tags;
    }

    public String buildAdminKey(){
        return "页码" + getPage()
                + ":每页数量" + getLimit()
                + ":标题" + title
                + ":分类" + category
                + ":状态" + status;
    }
}
