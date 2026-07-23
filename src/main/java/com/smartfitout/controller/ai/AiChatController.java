package com.smartfitout.controller.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.smartfitout.common.enums.ChatEventTypeEnum;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.dto.ChatMemoryDTO;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.vo.ChatEventVO;
import com.smartfitout.pojo.vo.ConversationVO;
import com.smartfitout.aiservice.AiChatHistoryService;
import com.smartfitout.aiservice.AiChatService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/ai/chat")
@Slf4j
public class AiChatController {

    @Autowired
    private AiChatService aiChatService;

    @Autowired
    private AiChatHistoryService aiChatHistoryService;

    @Autowired
    private ChatClient chatClient;

    @PostMapping(value = "/memory/stream",produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ChatEventVO> chatStreamWithMemory(@RequestBody ChatMemoryDTO dto, HttpServletRequest request){
        Flux<ChatEventVO> streamFlux = aiChatService.chatStreamWithMemory(
                dto.getMessage(),
                dto.getConversationId(),
                dto.getClothesIds()
        );
        // 如果 RefreshInterceptor 检测到 token 即将过期，会在 request attribute 中存入新 token
        // 将其作为 PARAM(参数)事件发送给前端，避免 fetch API 无法读取响应头的问题
        String newToken = (String) request.getAttribute("X-New-Token");
        if (newToken != null) {
            ChatEventVO tokenEvent = ChatEventVO.builder()
                    .eventType(ChatEventTypeEnum.PARAM.getValue())
                    .eventData(Map.of("type", "token", "accessToken", newToken))
                    .build();
            return Flux.concat(Flux.just(tokenEvent), streamFlux);
        }
        return streamFlux;
    }

    /**
     * 查询当前用户的对话历史（分页）
     * 前端 AiChat.vue 调用，支持 page/limit 参数
     */
    @GetMapping(value = "/history", produces = "application/json;charset=UTF-8")
    public Result<Page<AiChatHistory>> getChatHistory(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int limit) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("未登录");
        }
        Page<AiChatHistory> result = aiChatHistoryService.page(
                new Page<>(page, limit),
                new LambdaQueryWrapper<AiChatHistory>()
                        .eq(AiChatHistory::getUserId, userId)
                        .orderByDesc(AiChatHistory::getCreatedAt)
        );
        return Result.ok(result);
    }

    /**
     * 获取当前用户的会话列表（按 conversationId 分组）
     * 前端对话列表展示用
     */
    @GetMapping(value = "/conversations", produces = "application/json;charset=UTF-8")
    public Result<List<ConversationVO>> getConversationList() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("未登录");
        }
        List<ConversationVO> list = aiChatHistoryService.getConversationList(userId);
        return Result.ok(list);
    }

    /**
     * 删除指定会话（DB 历史 + Redis 记忆）
     * 前端删除对话用
     */
    @DeleteMapping(value = "/conversation/{conversationId}")
    public Result deleteConversation(@PathVariable String conversationId) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("未登录");
        }
        boolean ok = aiChatHistoryService.deleteConversation(conversationId, userId);
        return ok ? Result.ok() : Result.fail("会话不存在或无权删除");
    }

    /**
     * AI 生成穿搭内容摘要（同步短调用）
     * Body: { "content": "穿搭方案正文..." }
     */
    @PostMapping("/summary")
    public Result generateSummary(@RequestBody Map<String, String> body) {
        try {
            String content = body.get("content");
            if (content == null || content.isBlank()) {
                return Result.fail("内容不能为空");
            }
            String prompt = "请根据以下穿搭方案内容，生成一句简短的摘要（不超过50个字，不要加引号或标点，直接输出摘要文字）：\n\n"
                    + content.substring(0, Math.min(content.length(), 1000));
            String summary = chatClient.prompt()
                    .user(prompt)
                    .call()
                    .content();
            if (summary != null) {
                summary = summary.trim().replaceAll("[\"\u201c\u201d\u300a\u300b\n\r]", "");
                if (summary.length() > 100) summary = summary.substring(0, 100);
            }
            return Result.ok(summary);
        } catch (Exception e) {
            log.error("生成摘要失败", e);
            return Result.fail("生成摘要失败");
        }
    }
}
