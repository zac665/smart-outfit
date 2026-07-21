package com.smartfitout.aiservice.function;

import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.service.ClothesService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.annotation.Description;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.BiFunction;

/**
 * Function Calling：查询当前用户的衣柜衣物列表
 * 支持按分类（上衣/下装/外套/鞋子/配饰/裙装/包袋）和季节（春季/夏季/秋季/冬季/四季）筛选
 */
@Component("wardrobeFunction")
@Description("查询当前用户的衣柜衣物列表，支持按分类、季节筛选。当需要了解用户有哪些衣服时调用此函数。")
@RequiredArgsConstructor
@Slf4j
public class WardrobeFunction implements BiFunction<WardrobeFunction.Request, ToolContext, String> {

    private final ClothesService clothesService;

    public record Request(String category, String season) {}

    @Override
    public String apply(Request request, ToolContext toolContext) {
        Long userId = (Long) toolContext.getContext().get("userId");
        if (userId == null) {
            return "无法获取当前用户信息，请先登录。";
        }

        log.info("[Function Calling] 查询衣柜, userId={}, category={}, season={}", userId, request.category(), request.season());

        List<Clothes> clothes = clothesService.lambdaQuery()
                .eq(Clothes::getUserId, userId)
                .eq(request.category() != null && !request.category().isEmpty(), Clothes::getCategory, request.category())
                .eq(request.season() != null && !request.season().isEmpty(), Clothes::getSeason, request.season())
                .list();

        if (clothes.isEmpty()) {
            return "衣柜中没有符合条件的衣物。";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("衣柜中共有 ").append(clothes.size()).append(" 件衣物：\n\n");
        for (Clothes c : clothes) {
            sb.append("- ");
            if (c.getColor() != null) sb.append("[").append(c.getColor()).append("] ");
            sb.append(c.getName());
            if (c.getCategory() != null) sb.append(" (").append(c.getCategory()).append(")");
            if (c.getSeason() != null) sb.append(" [").append(c.getSeason()).append("]");
            if (c.getMaterial() != null) sb.append(" 材质:").append(c.getMaterial());
            if (c.getTags() != null && !c.getTags().isEmpty()) {
                sb.append(" 标签:").append(String.join(",", c.getTags()));
            }
            if (c.getImage() != null) sb.append(" 图片:").append(c.getImage());
            sb.append("\n");
        }
        return sb.toString();
    }
}
