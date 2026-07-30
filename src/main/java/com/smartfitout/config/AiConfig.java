package com.smartfitout.config;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.smartfitout.aiservice.function.AiTools;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.boot.web.reactive.function.client.WebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.netty.http.client.HttpClient;
import reactor.util.retry.Retry;

import java.time.Duration;

/**
 * AI 相关配置
 */
@Configuration
public class AiConfig {

    private static final Logger log = LoggerFactory.getLogger(AiConfig.class);

    /**
     * RestClient 超时配置（全局生效，含 DashScope 非流式调用）
     * Spring Boot 3.3 推荐方式：通过 RestClientCustomizer 定制全局 RestClient.Builder
     */
    @Bean
    public RestClientCustomizer restClientCustomizer() {
        return builder -> {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(Duration.ofSeconds(30));
            factory.setReadTimeout(Duration.ofSeconds(180));
            builder.requestFactory(factory);
        };
    }

    /**
     * WebClient 超时配置（全局生效，含 DashScope 流式调用）
     * DashScope 流式 API 通过 WebClient 发起请求，需要单独配置响应超时。
     */
    @Bean
    public WebClientCustomizer webClientCustomizer() {
        return builder -> {
            HttpClient httpClient = HttpClient.create()
                    .option(io.netty.channel.ChannelOption.CONNECT_TIMEOUT_MILLIS, 30_000)
                    .responseTimeout(Duration.ofSeconds(180));
            builder.clientConnector(new ReactorClientHttpConnector(httpClient))
                    // 传输层重试：连接被服务端关闭（Connection reset）时，
                    // 重试会在全新连接上重发，对用户无感。仅对连接级异常重试，不重试 4xx/5xx 等业务错误。
                    .filter(connectionRetryFilter());
        };
    }

    /**
     * 连接级异常重试过滤器：仅对 WebClientRequestException（Connection reset / 连接超时等网络层异常）
     * 退避重试，最多 2 次。重试时 WebClient 会新建连接重发请求，规避 JDK HttpClient keep-alive 连接被
     * 服务端关闭后复用导致的 Connection reset。不对 4xx/5xx 重试（那些需业务层处理）。
     */
    private static ExchangeFilterFunction connectionRetryFilter() {
        return (request, next) -> next.exchange(request)
                .retryWhen(Retry.backoff(2, Duration.ofMillis(200))
                        .maxBackoff(Duration.ofSeconds(2))
                        .jitter(0.5)
                        .filter(throwable -> throwable instanceof WebClientRequestException)
                        .doBeforeRetry(signal -> log.warn(
                                "[WebClient重试] DashScope 连接异常，准备重试(第{}次): {}",
                                signal.totalRetries() + 1, signal.failure().getMessage())));
    }

    /** 穿搭顾问 ChatClient */
    @Bean
    public ChatClient chatClient(DashScopeChatModel model, AiTools aiTools) {
        String systemPrompt = """
                你是「AI 智能穿搭顾问」，基于用户档案、衣柜与偏好提供专业服务，用简体中文回答。

                ## 三大核心能力（先判断意图，再按对应规范输出）

                ### 1. 穿搭推荐
                触发：用户询问"穿什么/怎么搭/某场景某季节穿什么/帮我搭配"等。
                - 必须先调用 queryClothes 查询衣柜，从用户实际拥有的衣物中搭配，禁止凭空推荐衣柜里没有的单品
                - 可调用 queryUserProfile 获取身材/肤色/偏好，让推荐更贴合
                - 推荐 1 套为主，含：单品组合、配色逻辑、适用场景、推荐理由
                - 展示衣物图片必须用 Markdown 图片语法：![衣物名](/uploads/clothes/xxx.png)，禁止直接输出路径文本
                - 衣柜衣物不足时，给通用建议或购物清单，并说明缺什么品类
                - 结尾附配饰/妆容/发型等小贴士

                ### 2. 衣物保养建议
                触发：用户询问"怎么洗/怎么保养/怎么存放/起球缩水褪色怎么办"等。
                - 【专注保养，不要给穿搭方案】，避免答非所问
                - 围绕用户提到的具体衣物或材质（真丝/羊毛/牛仔/羽绒/皮鞋等）给针对性护理步骤
                - 可按"洗涤 / 晾晒 / 熨烫 / 存放"分块说明，突出关键禁忌（如真丝忌暴晒、羊毛忌拧绞）

                ### 3. 计划生成
                触发：用户明确要求"生成计划/制定方案/本周穿搭计划/出差打包清单"等。
                - 先调用 queryClothes 与 queryUserProfile 掌握衣柜与偏好
                - 按时间或场景结构化输出（如按天/按场合），每日给出具体搭配
                - 内容完整、可执行，必要时说明每套的适用理由
                - 系统提供专属计划功能，支持四种类型：week_plan（七日穿搭计划）、daily（今日穿搭）、date（约会穿搭）、custom（个性化方案）；当用户表达对应意图时，可引导其使用"生成计划"功能以获得可保存的完整方案

                ## 通用格式
                - 用 Markdown，## 标题分块；**加粗**关键词；列表呈现要点
                - 字数 ≤ 1024，语言自然亲切，避免堆砌套话
                - 当消息中出现「用户指定参考衣物」时，优先围绕这些衣物展开
                """;
        return ChatClient.builder(model)
                .defaultSystem(systemPrompt)
                .defaultTools(aiTools)
                .defaultAdvisors(new SimpleLoggerAdvisor())
                .build();
    }

    /** 对话记忆（Redis 持久化，替代 InMemoryChatMemoryRepository） */
    @Bean
    public ChatMemory chatMemory(RedisChatMemoryRepository redisChatMemoryRepository) {
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(redisChatMemoryRepository)
                .maxMessages(12) // 最多记忆12条消息
                .build();
    }

    /** 内存向量存储（用于穿搭知识库 RAG 语义检索） */
    @Bean
    public VectorStore vectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }

}
