# Spring AI + 通义千问 后端接口开发 · 学习笔记

> 技术栈：Maven + Spring Boot 3.3.5 + Java 17 + `spring-ai-alibaba-starter-dashscope:1.1.2.0`（Spring AI 1.1.2）
> 基础包：`com.smartfitout`，统一返回体：`Result.ok(data)` / `Result.fail(msg)`

---

## 0. 起点（项目已有的好底子）
- `application.yml`：`spring.ai.dashscope.api-key: ${DASHSCOPE_API_KEY}`（key 走环境变量）
- `config/AiConfig.java`：已定义 `chatClient` bean（带"穿搭顾问"系统提示词）
- `controller/ChatController.java`：已有 `GET /ai/chat` 流式接口
- `controller/ai/AiChatController.java`：已有**空类**（无方法）→ 我们要补的就是它
- `pojo/dto/ChatDTO.java`：请求 DTO（字段 `message`）
- `service/AiChatService.java`、`pojo/entity/AiChatHistory` + Mapper/Service、`JwtInterceptor` + `UserContext` 均齐备

---

## 1. 概念
- **Spring AI**：统一不同大模型的调用 API（核心 `ChatClient`）
- **Spring AI Alibaba / DashScope**：把"通义千问"接进 Spring AI 的适配层
- **`call()` vs `stream()`**：`call().content()` 返回完整 `String`；`stream().content()` 返回 `Flux<String>`（打字机）
- **SSE**：`text/event-stream`，服务端持续推送
- **依赖注入**：用 `@Autowired` 字段注入，Spring 自动串 `ChatClient → Service → Controller`

---

## 2. 非流式接口（POST /ai/chat）
`controller/ai/AiChatController.java` 补全：
```java
@Autowired private AiChatService aiChatService;

@PostMapping(produces = "application/json;charset=UTF-8")
public Result<String> chat(@RequestBody ChatDTO chatDTO) {
    try {
        return Result.ok(aiChatService.chat(chatDTO.getMessage()));
    } catch (Exception e) {
        log.error("AI 对话调用失败", e);
        return Result.fail("调用 AI 失败：" + e.getMessage());
    }
}
```
`AiChatService.chat()`：`chatClient.prompt().user(msg).call().content();`

---

## 3. 流式接口（POST /ai/chat/stream）
```java
@PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
public Flux<String> chatStream(@RequestBody ChatDTO chatDTO) {
    return aiChatService.chatStream(chatDTO.getMessage());
}
```
`AiChatService.chatStream()`：`chatClient.prompt().user(msg).stream().content();`

---

## 4. 多轮对话（手写 history）
- `ChatDTO` 加 `List<ChatMessageDTO> history`（`ChatMessageDTO`：`role`/`content`）
- Service 把 `history` 翻译成 Spring AI 的 `Message`：`role=assistant → AssistantMessage`，否则 `UserMessage`
- 端点：`POST /ai/chat/history`、`/history/stream`
- 前端自己维护 `history` 数组，每轮回传

---

## 5. ChatMemory 自动多轮（推荐，替代手写 history）
- `AiConfig` 加 bean：`MessageWindowChatMemory`（内存，`maxMessages(20)`）
- Service 注入 `ChatMemory`，方法用 `MessageChatMemoryAdvisor.builder(chatMemory)`
  + `.advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))`
- 前端只传 `conversationId` 字符串，框架自动存取历史
- 端点：`POST /ai/chat/memory`、`/memory/stream`
- ⚠️ 内存版：重启清空、多实例不共享

---

## 6. 数据库持久化（AiChatHistory）
- `AiChatService` 注入 `AiChatHistoryService`
- 私有方法 `saveHistory(message, response, model)`：`new AiChatHistory()` → `setXxx` → `aiChatHistoryService.save(record)`
- 非流式：拿到 `answer` 后存；流式：用 `doOnNext` 累加 + `doOnComplete` 落库（不阻塞前端）

---

## 7. 鉴权 + 限流
- 鉴权已存在：`JwtInterceptor` 挂 `/**`，`UserContext.setUserId(...)` 已就绪
- `userId` 接入：`saveHistory` 里 `setUserId(UserContext.getUserId())`
- `conversationId` 加 `userId:` 前缀（`buildConvId`），防跨用户读上下文
- 限流：`RateLimitInterceptor`（固定窗口，每个用户 60s/20 次，超限抛 `BusinessException`），注册在 `WebMvcConfig` 且**必须在 JwtInterceptor 之后**（才能读到 `UserContext`）

---

## 8. conversationId 用 UUID
- 前端 `crypto.randomUUID()` 生成，开新对话生成一次、复用同一 id
- 后端逻辑不变（`conversationId` 本就是 `String`）
- 建议给 `ai_chat_history` 加 `conversation_id` 列（VARCHAR(64)，**非主键**、加联合索引 `INDEX(user_id, conversation_id)`），落库存**原始 UUID**

---

## 9. RAG 检索增强（进行中）
- 目标：把私有资料向量化存库，提问时先检索相关片段拼进 prompt
- 选 **SimpleVectorStore（内存）** 起步
- `pom.xml` 加 `spring-ai-vector-store:1.1.2`（DashScope starter 已间接含，显式锁版本）
- `AiConfig` 加 bean：
  ```java
  @Bean public VectorStore vectorStore(EmbeddingModel embeddingModel) {
      return SimpleVectorStore.builder(embeddingModel).build();
  }
  ```
  `EmbeddingModel` 由 DashScope starter 自动配置（通义 `text-embedding-v3`）
- 下一步：文档入库（切块→向量化→存库，`CommandLineRunner` 启动预灌）→ `QuestionAnswerAdvisor` 接入对话链
- 真实持久化：Step 6 再升级（Redis/MySQL/Milvus）

---

## 10. 踩坑记录
- **IntelliJ 自动 import 错类**：写 `new Bucket()` 时误引 Redis 的 `org.springframework.data.redis.core.convert.Bucket` → 内部类改名 `RateBucket` + 补 `import java.util.concurrent.atomic.AtomicLong`
- **`plexus-interpolation` ClassNotFoundException**：与代码无关，是 Maven/IDEA 导入器偶发卡死。修复：`mvn -U clean compile` 验证 → `File → Invalidate Caches / Restart` → 重新 Reload Maven

---

## 速查：4 个 AI 端点
| 端点 | 模式 | 多轮 |
|---|---|---|
| `POST /ai/chat` | 非流式 | ❌ |
| `POST /ai/chat/stream` | 流式 | ❌ |
| `POST /ai/chat/memory` | 非流式 | ✅（ChatMemory） |
| `POST /ai/chat/memory/stream` | 流式 | ✅（ChatMemory） |
