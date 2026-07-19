package com.smartfitout.config;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * AI 相关配置
 * 1. 声明穿搭顾问 ChatClient（不在此处挂载「共享记忆」，记忆在 AiChatServiceImpl 中按用户隔离）
 * 2. 声明异步任务线程池，用于「穿搭计划」异步生成，避免阻塞 Tomcat 请求线程
 */
@Configuration
public class AiConfig {

    /** AI 异步任务线程池（七日穿搭 / 每日穿搭 / 约会搭配等方案生成） */
    @Bean("aiTaskExecutor")
    public Executor aiTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("ai-plan-");
        // 队列满时由调用方线程直接执行，防止任务丢失
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }

    /** 穿搭顾问 ChatClient */
    @Bean
    public ChatClient chatClient(DashScopeChatModel model) {
        return ChatClient.builder(model)
                .defaultSystem("你是「AI 智能穿搭顾问」，专注于根据用户身材、衣柜与偏好，给出实用、具体的穿搭建议。" +
                        "回答请使用简体中文，结构清晰，可适当使用 Markdown。" +
                        "若用户衣柜信息不足，请明确说明并给出通用建议。" +
                        "可以告诉我应该搭配什么样的衣物。")
                .defaultAdvisors(getLoggerAdvisor())
                .build();
    }

    private static SimpleLoggerAdvisor getLoggerAdvisor() {
        return new SimpleLoggerAdvisor();
    }
}
