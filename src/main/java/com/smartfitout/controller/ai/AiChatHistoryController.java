package com.smartfitout.controller.ai;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.mapper.AiChatHistoryMapper;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.AiChatHistory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 对话历史
 * 端点：GET /ai/chat/history   （分页，按时间倒序，仅当前用户）
 */
@RestController
@RequestMapping("/ai/chat/history")
@Slf4j
@RequiredArgsConstructor
public class AiChatHistoryController {

    private final AiChatHistoryMapper aiChatHistoryMapper;

    @GetMapping
    public Result getHistory(
            @RequestParam(defaultValue = "1") Integer page,
            @RequestParam(defaultValue = "20") Integer limit) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        Page<AiChatHistory> mpPage = Page.of(page, limit);
        aiChatHistoryMapper.selectPage(mpPage,
                new QueryWrapper<AiChatHistory>().eq("user_id", userId).orderByDesc("created_at"));
        return Result.ok(PageDTO.of(mpPage, AiChatHistory.class));
    }
}
