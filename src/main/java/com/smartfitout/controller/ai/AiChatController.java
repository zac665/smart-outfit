package com.smartfitout.controller.ai;

import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.pojo.dto.ChatDTO;
import com.smartfitout.pojo.dto.ChatMemoryDTO;
import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.service.AiChatHistoryService;
import com.smartfitout.service.AiChatService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.util.List;

@RestController
@RequestMapping("/ai/chat")
@Slf4j
public class AiChatController {

    @Autowired
    private AiChatService aiChatService;

    @Autowired
    private AiChatHistoryService aiChatHistoryService;

    //非流式对话
    @PostMapping(produces = "application/json;charset=UTF-8")
    public Result<String> chat(@RequestBody ChatDTO chatDTO){
        try {
            String answer=aiChatService.chat(chatDTO.getMessage());
            return Result.ok(answer);
        } catch (Exception e) {
            log.error("AI对话调用失败",e);
            return Result.fail("AI对话调用失败"+e.getMessage());
        }
    }

    //流式
    @PostMapping(value = "/stream",produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> chatStream(@RequestBody ChatDTO chatDTO){
        //不能用Result包装，直接返回Flux<String>
        return aiChatService.chatStream(chatDTO.getMessage());
    }

    //多轮对话：非流式
    @PostMapping(value="/history",produces = "application/json;charset=UTF-8")
    public Result<String> chatWithHistory(@RequestBody ChatDTO chatDTO){
        try {
            String answer=aiChatService.chatWithHistory(chatDTO.getMessage(),chatDTO.getHistory());
            return Result.ok(answer);
        } catch (Exception e) {
            log.error("AI多轮对话调用失败",e);
            return Result.fail("AI多轮对话调用失败"+e.getMessage());
        }
    }

    //多轮对话：流式
    @PostMapping(value = "/history/stream",produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> chatStreamWithHistory(@RequestBody ChatDTO chatDTO){
        return aiChatService.chatStreamWithHistory(chatDTO.getMessage(),chatDTO.getHistory());
    }

    //ChatMemory多轮：非流式
    @PostMapping(value="/memory",produces = "application/json;charset=UTF-8")
    public Result<String> chatWithMemory(@RequestBody ChatMemoryDTO dto){
        try {
            String answer=aiChatService.ChatWithMemory(dto.getMessage(),dto.getConversationId());
            return Result.ok(answer);
        }catch (Exception e){
            log.error("AI多轮对话调用失败",e);
            return Result.fail("AI多轮对话调用失败"+e.getMessage());
        }
    }
    @PostMapping(value = "/memory/stream",produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> chatStreamWithMemory(@RequestBody ChatMemoryDTO dto, HttpServletRequest request){
        Flux<String> streamFlux = aiChatService.chatStreamWithMemory(
                dto.getMessage(),
                dto.getConversationId(),
                dto.getUseRag(),
                dto.getClothesIds()
        );
        // 如果 RefreshInterceptor 检测到 token 即将过期，会在 request attribute 中存入新 token
        // 将其作为 SSE 事件发送给前端，避免 fetch API 无法读取响应头的问题
        String newToken = (String) request.getAttribute("X-New-Token");
        if (newToken != null) {
            String tokenEvent = String.format("{\"type\":\"token\",\"accessToken\":\"%s\"}", newToken);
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
