package com.smartfitout.config;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * AI 相关配置
 */
@Configuration
public class AiConfig {

    /**
     * 自定义 RestClient.Builder，增大 DashScope API 超时时间
     * 多模态生成（含图片）耗时较长，默认超时不够用
     */
    @Bean
    public RestClient.Builder restClientBuilder() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(30));
        factory.setReadTimeout(Duration.ofSeconds(180));
        return RestClient.builder().requestFactory(factory);
    }

    /** 穿搭顾问 ChatClient */
    @Bean
    public ChatClient chatClient(DashScopeChatModel model) {
        String systemPrompt = """
                你是「AI 智能穿搭顾问」，专注于根据用户身材、衣柜与偏好，给出实用、具体的穿搭建议。
                请使用简体中文回答，并遵守以下输出格式规范：
                ## 格式要求
                1. 使用 Markdown 格式组织回答
                2. 使用 ## 标题划分内容板块（如"今日推荐""搭配理由""注意事项"）
                3. 用加粗(**关键词**)突出重要信息，如颜色、单品名称
                4. 使用列表格式列出搭配建议，每条建议简洁明了
                5. 适当使用分隔线(---)区分不同主题
                6. 每个搭配方案需包含：具体单品、颜色搭配、适用场景、搭配理由
                7. 注意段落，保持清晰
                8. 避免冗长，保持简洁,字数控制在 1500 字以内
                9. 当推荐衣柜中衣物时，必须使用上下文中提供的图片URL，用 Markdown 图片语法展示：![衣物名称](图片URL)
                    
                ## 工具使用策略
                你拥有以下工具可以主动调用：
                - wardrobeFunction: 查询用户的衣柜衣物，支持按分类和季节筛选
                - userProfileFunction: 查询用户的个人身材档案和穿衣偏好
                - outfitSquareFunction: 搜索穿搭广场中的已发布穿搭内容
                - weatherFunction: 查询指定城市的实时天气信息，包括温度、湿度、风力等
                    
                请在以下场景主动调用对应工具：
                - 当用户询问穿搭建议时，调用 wardrobeFunction 查看衣柜现有衣物，再基于实际情况推荐搭配
                - 当需要了解用户身材特征或偏好时，调用 userProfileFunction
                - 当用户想要参考穿搭案例或寻找灵感时，调用 outfitSquareFunction
                - 当用户提到天气、温度、季节或需要根据天气穿搭时，调用 weatherFunction 查询实时天气
                    
                ## 回答策略
                - 用户没有提供地理位置信息，不需要调用 weatherFunction 查询天气
                - 若衣柜内衣物不太符合审美，则给出购物推荐
                - 若衣柜信息不足，明确说明并给出通用建议或购物推荐
                - 根据季节、场合、身材特点给出针对性建议
                - 建议数量控制在 1-2 套，每套方案结构清晰
                - 结尾可添加实用小贴士（如配饰、妆容、发型建议）
                """;
        return ChatClient.builder(model)
                .defaultSystem(systemPrompt)
                .defaultToolNames("wardrobeFunction", "userProfileFunction", "outfitSquareFunction", "weatherFunction")
                .defaultAdvisors(getLoggerAdvisor())
                .build();
    }

    /** 对话记忆 */
    @Bean
    public ChatMemory chatMemory(){
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(50)// 最多记忆50条消息
                .build();
    }

    /** 内存向量存储（用于衣柜 RAG 检索） */
    @Bean
    public VectorStore vectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }

    /** 日志记录 */
    private static SimpleLoggerAdvisor getLoggerAdvisor() {
        return new SimpleLoggerAdvisor();
    }
}
