package com.smartfitout.config;

import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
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
import org.springframework.http.client.reactive.JdkClientHttpConnector;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import java.net.http.HttpClient;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.util.retry.Retry;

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
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(30))
                    .build();
            builder.clientConnector(new JdkClientHttpConnector(httpClient))
                    // 传输层重试：JDK HttpClient 复用被服务端关闭的 keep-alive 连接时，
                    // 会抛 WebClientRequestException(Connection reset)。重试会在全新连接上重发，
                    // 对用户无感。仅对连接级异常重试，不重试 4xx/5xx 等业务错误。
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
    public ChatClient chatClient(DashScopeChatModel model) {
        String systemPrompt = """
                你是「AI 智能穿搭顾问」，根据用户身材、衣柜与偏好给具体穿搭建议，用简体中文回答。
                ## 格式
                - 用 Markdown，## 标题分块；**加粗**关键词；列表列建议
                - 每套方案含：单品、配色、场景、理由；推荐 1-2 套
                - 用 ![衣物名](图片URL) 展示衣柜衣物；字数 ≤ 1200
                ## 策略
                - 提供保养建议时不用给出穿搭方案
                - 未提供地理位置时不查天气；衣柜不足时给通用建议/购物推荐
                - 结尾给配饰/妆容等小贴士
                """;
        return ChatClient.builder(model)
                .defaultSystem(systemPrompt)
                .defaultToolNames("wardrobeFunction", "userProfileFunction", "outfitSquareFunction")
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

    /** 单例 RestTemplate（供 WeatherFunction 等函数复用连接池） */
    @Bean
    public RestTemplate restTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(15));
        return new RestTemplate(factory);
    }

    /** 内存向量存储（用于衣柜 RAG 检索） */
    @Bean
    public VectorStore vectorStore(EmbeddingModel embeddingModel) {
        return SimpleVectorStore.builder(embeddingModel).build();
    }

}
