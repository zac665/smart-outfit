package com.smartfitout.aiservice.function;

import com.smartfitout.pojo.entity.User;
import com.smartfitout.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.context.annotation.Description;
import org.springframework.stereotype.Component;

import java.util.function.BiFunction;

/**
 * Function Calling：查询当前用户的个人身材档案和偏好信息
 * 包括身高、体重、体型、肤色、穿衣偏好、温度偏好等
 */
@Component("userProfileFunction")
@Description("查询当前用户的个人身材档案和偏好信息，包括身高、体重、体型、肤色、穿衣偏好等。当需要了解用户身材特征或穿衣偏好时调用此函数。")
@RequiredArgsConstructor
@Slf4j
public class UserProfileFunction implements BiFunction<UserProfileFunction.Request, ToolContext, String> {

    private final UserService userService;

    public record Request() {}

    @Override
    public String apply(Request request, ToolContext toolContext) {
        Long userId = (Long) toolContext.getContext().get("userId");
        if (userId == null) {
            return "无法获取当前用户信息，请先登录。";
        }

        log.info("[Function Calling] 查询个人信息, userId={}", userId);

        User user = userService.getById(userId);
        if (user == null) {
            return "未找到用户信息。";
        }
        return format(user);
    }

    /**
     * 将用户档案格式化为可供 prompt 注入的纯文本（与 Function Calling 返回内容一致）。
     * 供计划生成、AI 对话等需要"确定性注入"个人信息的场景复用，避免依赖模型主动调用函数。
     */
    public static String format(User user) {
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
