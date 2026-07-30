package com.smartfitout.aiservice.function;

import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.Content;
import com.smartfitout.pojo.entity.User;
import com.smartfitout.service.ClothesService;
import com.smartfitout.service.ContentService;
import com.smartfitout.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * AI 工具集（Function Calling）
 * 使用 Spring AI @Tool 注解，AI 模型会自动判断何时调用哪个工具。
 * 相比 BiFunction 写法：无需 record Request、无需实现接口、无需 @Description，一个方法即一个工具。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class AiTools {

    private final ClothesService clothesService;
    private final UserService userService;
    private final ContentService contentService;

    // ==================== 工具1：查询衣柜 ====================

    @Tool(description = "查询当前用户的衣柜衣物列表，支持按分类、季节筛选。当需要了解用户有哪些衣服、或需要为用户指定的衣物从衣柜中找搭配单品时，必须调用此函数获取衣柜实际数据。")
    public String queryClothes(
            @ToolParam(description = "衣物分类筛选，如：上衣/下装/外套/鞋子/配饰/裙装/包袋，不填则查全部", required = false) String category,
            @ToolParam(description = "季节筛选，如：春秋季/夏季/冬季/四季，不填则查全部", required = false) String season,
            ToolContext toolContext) {

        Long userId = (Long) toolContext.getContext().get("userId");
        if (userId == null) {
            return "无法获取当前用户信息，请先登录。";
        }

        log.info("[Tool] 查询衣柜, userId={}, category={}, season={}", userId, category, season);

        List<Clothes> clothes = clothesService.lambdaQuery()
                .eq(Clothes::getUserId, userId)
                .eq(category != null && !category.isEmpty(), Clothes::getCategory, category)
                .eq(season != null && !season.isEmpty(), Clothes::getSeason, season)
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

    // ==================== 工具2：查询用户档案 ====================

    @Tool(description = "查询当前用户的个人身材档案和偏好信息，包括身高、体重、体型、肤色、穿衣偏好等。当需要了解用户身材特征或穿衣偏好时调用此函数。")
    public String queryUserProfile(ToolContext toolContext) {

        Long userId = (Long) toolContext.getContext().get("userId");
        if (userId == null) {
            return "无法获取当前用户信息，请先登录。";
        }

        log.info("[Tool] 查询个人信息, userId={}", userId);

        User user = userService.getById(userId);
        if (user == null) {
            return "未找到用户信息。";
        }
        return formatUserProfile(user);
    }

    // ==================== 工具3：搜索穿搭广场 ====================

    @Tool(description = "搜索穿搭广场中已发布的穿搭内容，按关键词或标签匹配。当需要参考穿搭案例或推荐穿搭内容时调用此函数。")
    public String searchOutfitSquare(
            @ToolParam(description = "搜索关键词，如：约会穿搭、夏季清凉、职场通勤") String keyword,
            ToolContext toolContext) {

        log.info("[Tool] 搜索穿搭广场, keyword={}", keyword);

        if (keyword == null || keyword.isEmpty()) {
            return "请提供搜索关键词。";
        }

        List<Content> contents = contentService.lambdaQuery()
                .eq(Content::getStatus, "published")
                .and(wrapper -> wrapper
                        .like(Content::getTitle, keyword)
                        .or()
                        .like(Content::getSummary, keyword)
                        .or()
                        .like(Content::getContent, keyword)
                )
                .orderByDesc(Content::getLikes)
                .last("LIMIT 5")
                .list();

        if (contents.isEmpty()) {
            return "穿搭广场中没有找到与「" + keyword + "」相关的内容。";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("穿搭广场搜索结果（关键词：").append(keyword).append("）：\n\n");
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

    // ==================== 公共工具方法 ====================

    /**
     * 将用户档案格式化为可供 prompt 注入的纯文本。
     * 供计划生成、AI 对话等需要"确定性注入"个人信息的场景复用，避免依赖模型主动调用函数。
     */
    public static String formatUserProfile(User user) {
        if (user == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append("用户个人信息：\n");
        if (user.getNickname() != null) sb.append("- 昵称: ").append(user.getNickname()).append("\n");
        if (user.getGender() != null) sb.append("- 性别: ").append(user.getGender()).append("\n");
        if (user.getAge() != null) sb.append("- 年龄: ").append(user.getAge()).append("岁\n");
        if (user.getHeight() != null) sb.append("- 身高: ").append(user.getHeight()).append("cm\n");
        if (user.getWeight() != null) sb.append("- 体重: ").append(user.getWeight()).append("kg\n");
        if (user.getBodyType() != null) sb.append("- 体型: ").append(user.getBodyType()).append("\n");
        if (user.getSkinTone() != null) sb.append("- 肤色: ").append(user.getSkinTone()).append("\n");
        if (user.getOutfitPreferences() != null) sb.append("- 穿衣偏好: ").append(user.getOutfitPreferences()).append("\n");
        if (user.getTempPreference() != null) sb.append("- 温度偏好: ").append(user.getTempPreference()).append("\n");
        return sb.toString();
    }
}
