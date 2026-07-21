package com.smartfitout.controller.ai;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.smartfitout.common.enums.ChatEventTypeEnum;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.dto.ChatMemoryDTO;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.vo.ChatEventVO;
import com.smartfitout.service.AiChatHistoryService;
import com.smartfitout.service.AiChatService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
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

    //查询当前用户的对话历史列表
    @GetMapping(value = "/history", produces = "application/json;charset=UTF-8")
    public Result<List<AiChatHistory>> getChatHistory() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("未登录");
        }
        List<AiChatHistory> list = aiChatHistoryService.list(
                new LambdaQueryWrapper<AiChatHistory>()
                        .eq(AiChatHistory::getUserId, userId)
                        .orderByDesc(AiChatHistory::getCreatedAt)
        );
        return Result.ok(list);
    }
}
