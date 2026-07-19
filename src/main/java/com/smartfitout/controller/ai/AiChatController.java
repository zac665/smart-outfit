package com.smartfitout.controller.ai;

import com.smartfitout.AiService.AiChatService;
import com.smartfitout.common.util.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AI 流式对话（SSE）
 * 端点：GET /ai/chat/stream
 *
 * 说明：浏览器 EventSource 无法自定义请求头，因此前端把 token 放在 query 参数中。
 * 该接口需在 WebMvcConfig 的 JwtInterceptor 排除列表中放行（见交付说明 README）。
 */
@RestController
@RequestMapping("/ai/chat")
@Slf4j
@RequiredArgsConstructor
public class AiChatController {

    private final AiChatService aiChatService;
    private final JwtUtil jwtUtil;

    @GetMapping(value = "/stream", produces = "text/event-stream;charset=UTF-8")
    public void streamChat(
            @RequestParam String message,
            @RequestParam(required = false, defaultValue = "false") String useRag,
            @RequestParam(required = false) String clothesIds,
            @RequestParam(required = false) String token,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {

        // 鉴权：优先取 query 参数 token，兼容 Authorization 请求头
        Long userId = resolveUserId(token, request);
        if (userId == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED, "未登录或登录已过期");
            return;
        }

        response.setContentType("text/event-stream;charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        response.setHeader("Cache-Control", "no-cache");
        response.setHeader("Connection", "keep-alive");
        response.setHeader("X-Accel-Buffering", "no"); // 关闭代理缓冲，保证逐字推送
        PrintWriter writer = response.getWriter();

        // 空消息校验
        if (!StringUtils.hasText(message)) {
            writeSse(writer, "请输入你的穿搭问题～");
            writeSse(writer, "[DONE]");
            writer.flush();
            writer.close();
            return;
        }

        boolean rag = Boolean.parseBoolean(useRag);
        List<Long> ids = parseIds(clothesIds);

        long start = System.currentTimeMillis();
        StringBuilder full = new StringBuilder();
        try {
            aiChatService.streamChat(userId, message, rag, ids)
                    .doOnNext(chunk -> {
                        full.append(chunk);
                        writeSse(writer, chunk);
                    })
                    .blockLast(); // 阻塞当前请求线程，直到流结束（SSE 场景可接受）
            writeSse(writer, "[DONE]");
            writer.flush();
        } catch (Exception e) {
            log.error("AI 流式对话异常 userId={}", userId, e);
            writeSse(writer, "\n\n[生成失败，请稍后重试]");
            writeSse(writer, "[DONE]");
        } finally {
            aiChatService.saveHistory(userId, message, full.toString(), rag,
                    (int) (System.currentTimeMillis() - start));
            try {
                writer.close();
            } catch (Exception ignored) {
            }
        }
    }

    /** 解析 userId（兼容 query token 与请求头 Authorization） */
    private Long resolveUserId(String token, HttpServletRequest request) {
        String t = token;
        if (!StringUtils.hasText(t)) {
            String auth = request.getHeader("Authorization");
            if (StringUtils.hasText(auth) && auth.startsWith("Bearer ")) {
                t = auth.substring(7);
            }
        }
        if (!StringUtils.hasText(t)) {
            return null;
        }
        try {
            if (jwtUtil.validateToken(t) && "access".equals(jwtUtil.getTokenType(t))) {
                return jwtUtil.getUserId(t);
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    /** 解析衣物 ID（逗号分隔） */
    private List<Long> parseIds(String clothesIds) {
        if (!StringUtils.hasText(clothesIds)) {
            return Collections.emptyList();
        }
        List<Long> ids = new ArrayList<>();
        for (String s : clothesIds.split(",")) {
            try {
                ids.add(Long.parseLong(s.trim()));
            } catch (NumberFormatException ignored) {
            }
        }
        return ids;
    }

    /** 以 SSE 格式写出一段文本（保留换行，多行自动拆为多条 data:） */
    private void writeSse(PrintWriter writer, String chunk) {
        if (chunk == null) {
            return;
        }
        String[] lines = chunk.split("\n", -1);
        for (String line : lines) {
            writer.write("data:" + line + "\n");
        }
        writer.write("\n"); // 空行表示一个事件结束
        writer.flush();
    }
}
