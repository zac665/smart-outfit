package com.smartfitout.aiservice.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartfitout.aiservice.FashionKnowledgeRagService;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.mapper.KnowledgeMapper;
import com.smartfitout.pojo.entity.FashionKnowledge;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 穿搭知识库 RAG 向量检索服务实现
 *
 * 设计思路：
 * - 知识库是全局共享的（非 per-user），使用独立的 VectorStore 实例
 * - 启动时优先从 Redis 恢复已向量化的 Document（避免重复调用 Embedding API 浪费 token）
 * - Redis 无数据时从数据库加载启用状态的知识条目，调用 Embedding 后写入 Redis
 * - 检索时按语义相似度召回 topK 条知识片段，直接注入 prompt
 * - 管理端修改知识后触发 reloadKnowledgeBase()，从 DB 重新加载并重建向量索引
 */
@Service
@Slf4j
public class FashionKnowledgeRagServiceImpl implements FashionKnowledgeRagService {

    private final VectorStore knowledgeVectorStore;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final KnowledgeMapper knowledgeMapper;
    /** Redis 持久化 key */
    private static final String REDIS_KEY = RedisKeyConstant.KNOWLEDGE_VECTOR_KEY;
    /** Redis TTL：7天（知识库更新频率低，管理端修改后主动触发重建） */
    private static final long REDIS_TTL_DAYS = 7;

    /** 已索引的知识条目数 */
    private volatile int indexedCount = 0;
    /** 防止并发初始化 */
    private final AtomicBoolean initialized = new AtomicBoolean(false);

    public FashionKnowledgeRagServiceImpl(
            VectorStore vectorStore,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper,
            KnowledgeMapper knowledgeMapper) {
        this.knowledgeVectorStore = vectorStore;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.knowledgeMapper = knowledgeMapper;
    }

    /**
     * 应用启动后自动初始化知识库索引
     */
    @PostConstruct
    public void init() {
        try {
            doInit();
        } catch (Exception e) {
            log.error("[知识库RAG] 启动初始化失败，将在首次检索时重试: {}", e.getMessage(), e);
        }
    }

    @Override
    public List<String> searchRelevantKnowledge(String query, int topK) {
        // 懒加载兜底：如果启动时初始化失败，首次检索时重试
        if (!initialized.get()) {
            try {
                doInit();
            } catch (Exception e) {
                log.warn("[知识库RAG] 懒加载初始化失败，本次检索返回空: {}", e.getMessage());
                return Collections.emptyList();
            }
        }

        if (indexedCount == 0) {
            return Collections.emptyList();
        }

        try {
            List<Document> results = knowledgeVectorStore.similaritySearch(
                    SearchRequest.builder()
                            .query(query)              // 用户的问题文本
                            .topK(topK)                // 最多返回几条
                            .similarityThreshold(0.35) // 0.35 是一个宽松的下限：既能挡住明显无关的内容，又不会把"换了个说法但语义相关"的知识误杀
                            .build()
            );
            return results.stream()
                    .map(Document::getText)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("[知识库RAG] 语义检索异常，返回空: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    @Override
    public void reloadKnowledgeBase() {
        log.info("[知识库RAG] 手动触发知识库重建...");
        initialized.set(false);
        // 删除 Redis 缓存，强制从 DB 重新加载 + Embedding
        try {
            stringRedisTemplate.delete(REDIS_KEY);
        } catch (Exception e) {
            log.error("[知识库RAG] 删除 Redis 缓存失败，中止重建: {}", e.getMessage());
            initialized.set(true);
            return;
        }
        doInit();
        log.info("[知识库RAG] 知识库重建完成，共 {} 条", indexedCount);
    }

    @Override
    public int getIndexedCount() {
        return indexedCount;
    }

    // ===== 内部实现 =====

    private void doInit() {
        if (!initialized.compareAndSet(false, true)) {
            return; // 已在初始化中
        }

        // 1. 优先从 Redis 恢复（避免重复 Embedding 消耗 token）
        List<Document> restored = loadFromRedis();
        if (restored != null && !restored.isEmpty()) {
            knowledgeVectorStore.add(restored);
            indexedCount = restored.size();
            log.info("[知识库RAG] 从 Redis 恢复 {} 条知识索引", restored.size());
            return;
        }

        // 2. Redis 无数据，从数据库加载启用状态的知识条目并 Embedding
        List<FashionKnowledge> entries = loadFromDatabase();
        if (entries.isEmpty()) {
            log.warn("[知识库RAG] 数据库中无启用状态的知识条目");
            return;
        }

        List<Document> documents = entries.stream()
                .map(this::toDocument)
                .collect(Collectors.toList());

        // 3. 写入向量库（触发 Embedding API 调用）+ 持久化到 Redis
        knowledgeVectorStore.add(documents);
        saveToRedis(documents);
        indexedCount = documents.size();
        log.info("[知识库RAG] 知识库初始化完成，共索引 {} 条知识（已同步至 Redis）", documents.size());
    }

    /** 从数据库加载启用状态的知识条目 */
    private List<FashionKnowledge> loadFromDatabase() {
        try {
            return knowledgeMapper.selectList(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<FashionKnowledge>()
                            .eq(FashionKnowledge::getStatus, "active")
                            .orderByAsc(FashionKnowledge::getSort)
            );
        } catch (Exception e) {
            log.error("[知识库RAG] 从数据库加载知识失败: {}", e.getMessage(), e);
            return Collections.emptyList();
        }
    }

    /** 知识条目 → Document（metadata 记录分类，便于后续扩展按类别过滤） */
    private Document toDocument(FashionKnowledge entry) {
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("category", entry.getCategory());
        metadata.put("title", entry.getTitle());
        metadata.put("source", "fashion_knowledge_base");

        // 向量化文本 = 标题 + 内容（让 Embedding 模型同时理解主题和细节）
        String text = "【" + entry.getCategory() + "】" + entry.getTitle() + "\n" + entry.getContent();
        String docId = "knowledge_" + entry.getId();
        return new Document(docId, text, metadata);
    }

    // ===== Redis 持久化 =====

    private void saveToRedis(List<Document> documents) {
        try {
            List<DocEntry> entries = documents.stream()
                    .map(doc -> new DocEntry(doc.getId(), doc.getText(), doc.getMetadata()))
                    .collect(Collectors.toList());
            String json = objectMapper.writeValueAsString(entries);
            stringRedisTemplate.opsForValue().set(REDIS_KEY, json, REDIS_TTL_DAYS, TimeUnit.DAYS);
        } catch (Exception e) {
            log.warn("[知识库RAG] 写入 Redis 失败: {}", e.getMessage());
        }
    }

    private List<Document> loadFromRedis() {
        try {
            String json = stringRedisTemplate.opsForValue().get(REDIS_KEY);
            if (json == null || json.isEmpty()) {
                return null;
            }
            List<DocEntry> entries = objectMapper.readValue(json, new TypeReference<List<DocEntry>>() {});
            if (entries.isEmpty()) {
                return Collections.emptyList();
            }
            return entries.stream()
                    .map(e -> new Document(e.id, e.text, e.metadata))
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("[知识库RAG] 从 Redis 读取失败: {}", e.getMessage());
            return null;
        }
    }

    // ===== 内部数据结构 =====

    /** Redis 序列化用的中间结构 */
    private static class DocEntry {
        public String id;
        public String text;
        public Map<String, Object> metadata;

        public DocEntry() {}

        public DocEntry(String id, String text, Map<String, Object> metadata) {
            this.id = id;
            this.text = text;
            this.metadata = metadata;
        }
    }
}
