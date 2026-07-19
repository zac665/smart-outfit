package com.smartfitout.common.util;

import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.entity.User;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * AI 提示词 & RAG 上下文工具类
 * 纯文本构建，不涉及数据库访问；数据查询放在 Service 层。
 */
@Component
public class AiUtil {

    /** 系统人设提示词 */
    public String buildSystemPrompt() {
        return "你是「AI 智能穿搭顾问」，专注于根据用户身材、衣柜与偏好，给出实用、具体的穿搭建议。" +
                "回答请使用简体中文，结构清晰，可适当使用 Markdown。" +
                "若用户衣柜信息不足，请明确说明并给出通用建议。" +
                "可以告诉我应该搭配什么样的衣物。";
    }

    /**
     * 拼接 RAG 上下文（用户身材档案 + 衣柜衣物）
     * 当 useRag=true 或用户选中了具体衣物时，把这些信息作为上下文注入 Prompt
     */
    public String buildRagContext(List<Clothes> clothes, User user) {
        StringBuilder sb = new StringBuilder();
        sb.append("【用户身材档案】\n");
        if (user != null) {
            if (StringUtils.hasText(user.getHeight())) sb.append("- 身高：").append(user.getHeight()).append("cm\n");
            if (StringUtils.hasText(user.getWeight())) sb.append("- 体重：").append(user.getWeight()).append("kg\n");
            if (StringUtils.hasText(user.getGender())) sb.append("- 性别：").append(user.getGender()).append("\n");
            if (StringUtils.hasText(user.getBodyType())) sb.append("- 体型：").append(user.getBodyType()).append("\n");
            if (StringUtils.hasText(user.getSkinTone())) sb.append("- 肤色：").append(user.getSkinTone()).append("\n");
            if (StringUtils.hasText(user.getOutfitPreferences())) sb.append("- 穿搭偏好：").append(user.getOutfitPreferences()).append("\n");
            if (StringUtils.hasText(user.getTempPreference())) sb.append("- 体感偏好：").append(user.getTempPreference()).append("\n");
        } else {
            sb.append("- （暂无身材档案）\n");
        }

        sb.append("\n【用户衣柜】\n");
        if (clothes == null || clothes.isEmpty()) {
            sb.append("- （衣柜为空）\n");
        } else {
            for (Clothes c : clothes) {
                sb.append("- ").append(c.getName())
                        .append(" | 分类:").append(c.getCategory())
                        .append(" | 颜色:").append(c.getColor())
                        .append(" | 季节:").append(c.getSeason())
                        .append(" | 材质:").append(c.getMaterial())
                        .append(" | 状态:").append(c.getStatus());
                if (c.getTags() != null && !c.getTags().isEmpty()) {
                    sb.append(" | 标签:").append(String.join(",", c.getTags()));
                }
                sb.append("\n");
            }
        }
        return sb.toString();
    }

    /** 组合用户提问与 RAG 上下文 */
    public String buildUserPrompt(String message, String ragContext) {
        if (!StringUtils.hasText(ragContext)) {
            return message;
        }
        return "以下是该用户的身材档案与衣柜信息，请结合这些信息回答：\n"
                + ragContext + "\n\n【用户问题】\n" + message;
    }

    /** 构建穿搭计划提示词（七日 / 每日 / 约会 / 自定义） */
    public String buildPlanPrompt(String type, String ragContext) {
        String base = switch (type) {
            case "daily" ->
                    "请为这位用户推荐「今日穿搭」，给出一套完整搭配（上装、下装、鞋履、配饰），并说明理由。";
            case "date" ->
                    "请为这位用户设计一套「约会搭配」，突出浪漫精致感，并给出搭配理由。";
            case "custom" ->
                    "请结合该用户的衣柜，自由发挥一套穿搭方案，并说明适用场景。";
            default ->
                    "请为这位用户制定「未来七天的穿搭计划」，按周一至周日输出，每天给出完整搭配（上装/下装/鞋履/配饰）与简要理由，使用 Markdown 表格或列表。";
        };
        if (StringUtils.hasText(ragContext)) {
            return "以下是该用户的身材档案与衣柜信息：\n" + ragContext
                    + "\n\n" + base + "\n请优先使用其已有衣物进行组合。";
        }
        return base;
    }
}
