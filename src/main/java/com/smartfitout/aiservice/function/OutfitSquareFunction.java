package com.smartfitout.aiservice.function;

import com.smartfitout.pojo.entity.Content;
import com.smartfitout.service.ContentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.annotation.Description;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.BiFunction;

/**
 * Function Calling：搜索穿搭广场中已发布的穿搭内容
 * 按关键词匹配标题、摘要和标签
 */
@Component("outfitSquareFunction")
@Description("搜索穿搭广场中已发布的穿搭内容，按关键词或标签匹配。当需要参考穿搭案例或推荐穿搭内容时调用此函数。")
@RequiredArgsConstructor
@Slf4j
public class OutfitSquareFunction implements BiFunction<OutfitSquareFunction.Request, ToolContext, String> {

    private final ContentService contentService;

    public record Request(String keyword) {}

    @Override
    public String apply(Request request, ToolContext toolContext) {
        log.info("[Function Calling] 搜索穿搭广场, keyword={}", request.keyword());

        if (request.keyword() == null || request.keyword().isEmpty()) {
            return "请提供搜索关键词。";
        }

        // 查询已发布的内容，按关键词模糊匹配标题或摘要
        List<Content> contents = contentService.lambdaQuery()
                .eq(Content::getStatus, "published")
                .and(wrapper -> wrapper
                        .like(Content::getTitle, request.keyword())
                        .or()
                        .like(Content::getSummary, request.keyword())
                        .or()
                        .like(Content::getContent, request.keyword())
                )
                .orderByDesc(Content::getLikes)
                .last("LIMIT 5")
                .list();

        if (contents.isEmpty()) {
            return "穿搭广场中没有找到与「" + request.keyword() + "」相关的内容。";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("穿搭广场搜索结果（关键词：").append(request.keyword()).append("）：\n\n");
        for (Content c : contents) {
            sb.append("### ").append(c.getTitle()).append("\n");
            if (c.getAuthor() != null) sb.append("- 作者: ").append(c.getAuthor()).append("\n");
            if (c.getCategory() != null) sb.append("- 分类: ").append(c.getCategory()).append("\n");
            if (c.getSummary() != null) sb.append("- 摘要: ").append(c.getSummary()).append("\n");
            if (c.getTags() != null && !c.getTags().isEmpty()) {
                sb.append("- 标签: ").append(String.join(", ", c.getTags())).append("\n");
            }
            if (c.getCover() != null) sb.append("- 封面图片: ").append(c.getCover()).append("\n");
            if (c.getLikes() != null) sb.append("- 点赞数: ").append(c.getLikes()).append("\n");
            if (c.getViews() != null) sb.append("- 阅读量: ").append(c.getViews()).append("\n");
            sb.append("\n");
        }
        return sb.toString();
    }
}
