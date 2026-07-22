package com.smartfitout.aiservice;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.service.ClothesService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 衣柜 RAG 向量检索服务
 * - 将用户衣物转为文本描述，写入 SimpleVectorStore（内存向量检索）
 * - Document 列表同步持久化到 Redis，重启后自动恢复（无需 Redis Stack）
 * - 根据用户问题自动检索最相关的衣物条目，按 userId 过滤防止跨用户检索
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ClothesRagService {

    private final VectorStore vectorStore;
    private final ClothesService clothesService;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    /** 记录每个用户已索引的衣物 ID 集合，避免重复索引 */
    private final Map<Long, Set<Long>> indexedClothesMap = new ConcurrentHashMap<>();

    private static final String VECTOR_KEY_PREFIX = RedisKeyConstant.CLOTHES_VECTOR_KEY;
    private static final long VECTOR_TTL_HOURS = 24;

    // ===== 检索 =====

    /**
     * 根据用户问题，向量检索最相关的衣物描述
     * @param query 用户问题
     * @param userId 用户ID
     * @param topK 返回条数
     * @return 衣物描述文本列表
     */
    public List<String> searchRelevantClothes(String query, Long userId, int topK) {
        // 首次查询时自动索引（优先从 Redis 恢复）
        if (!indexedClothesMap.containsKey(userId)) {
            indexUserClothes(userId);
        }

        if (indexedClothesMap.getOrDefault(userId, Collections.emptySet()).isEmpty()) {
            return Collections.emptyList();
        }

        // 向量相似度检索：多检索 topK*5 条，再按 userId 过滤（SimpleVectorStore 不支持 metadata 过滤）
        int searchLimit = Math.max(topK * 5, 10);
        List<Document> results = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query)
                        .topK(searchLimit)
                        .similarityThreshold(0.3)
                        .build()
        );

        // 按 userId 过滤，防止跨用户检索
        String userIdStr = String.valueOf(userId);
        return results.stream()
                .filter(doc -> {
                    Object docUserId = doc.getMetadata().get("userId");
                    return docUserId != null && userIdStr.equals(String.valueOf(docUserId));
                })
                .limit(topK)
                .map(Document::getText)
                .collect(Collectors.toList());
    }

    // ===== 索引管理 =====

    /**
     * 索引指定用户的所有衣物到向量库
     * 优先从 Redis 恢复，Redis 无数据时从数据库查询并写入 Redis
     */
    public void indexUserClothes(Long userId) {
        // 1. 先尝试从 Redis 恢复
        List<Document> restored = loadFromRedis(userId);
        if (restored != null && !restored.isEmpty()) {
            vectorStore.add(restored);
            Set<Long> ids = extractClothesIds(restored);
            indexedClothesMap.put(userId, ids);
            log.info("用户 {} 从 Redis 恢复 {} 件衣物索引", userId, restored.size());
            return;
        }

        // 2. Redis 无数据，从数据库查询并构建
        List<Document> documents = buildDocumentsForUser(userId);
        if (documents.isEmpty()) {
            log.debug("用户 {} 无衣物数据，跳过索引", userId);
            indexedClothesMap.put(userId, Collections.emptySet());
            saveToRedis(userId, Collections.emptyList());
            return;
        }

        // 3. 写入向量库 + Redis
        addToVectorStore(userId, documents);
        log.info("用户 {} 已索引 {} 件衣物（已同步至 Redis）", userId, documents.size());
    }

    /**
     * 增量索引：新增单件衣物
     */
    public void indexSingleClothes(Clothes clothes) {
        vectorStore.add(Collections.singletonList(toDocument(clothes)));
        indexedClothesMap
                .computeIfAbsent(clothes.getUserId(), k -> new HashSet<>())
                .add(clothes.getId());
        upsertEntryToRedis(clothes);
    }

    /**
     * 删除衣物索引
     */
    public void removeClothesIndex(Long clothesId, Long userId) {
        vectorStore.delete(Collections.singletonList("clothes_" + clothesId));
        Set<Long> indexed = indexedClothesMap.get(userId);
        if (indexed != null) {
            indexed.remove(clothesId);
        }
        removeEntryFromRedis(clothesId, userId);
    }

    /**
     * 增量更新单件衣物索引（更新衣物时调用，避免全量重建）
     * 先按确定性 id 删除旧文档，再写入新文档，等价于单件 upsert；
     * 相比 reindexUserClothes 的全量重建，embedding 调用由 O(N) 降为 O(1)。
     */
    public void updateSingleClothesIndex(Clothes clothes) {
        try {
            vectorStore.delete(Collections.singletonList("clothes_" + clothes.getId()));
        } catch (Exception e) {
            log.warn("删除旧衣物索引失败，继续写入新索引, clothesId={}: {}", clothes.getId(), e.getMessage());
        }
        vectorStore.add(Collections.singletonList(toDocument(clothes)));
        indexedClothesMap
                .computeIfAbsent(clothes.getUserId(), k -> new HashSet<>())
                .add(clothes.getId());
        upsertEntryToRedis(clothes);
    }

    /**
     * 重新索引用户全部衣物（衣物增删改后调用）
     */
    public void reindexUserClothes(Long userId) {
        // 1. 删除旧的 Document
        deleteOldDocuments(userId);

        // 2. 从数据库重建
        List<Document> documents = buildDocumentsForUser(userId);
        if (documents.isEmpty()) {
            log.debug("用户 {} 无衣物数据，跳过重建索引", userId);
            indexedClothesMap.put(userId, Collections.emptySet());
            saveToRedis(userId, Collections.emptyList());
            return;
        }

        addToVectorStore(userId, documents);
        log.info("用户 {} 重建索引完成，共 {} 件衣物", userId, documents.size());
    }

    // ===== Redis 持久化 =====

    /** 序列化 Document 列表到 Redis */
    private void saveToRedis(Long userId, List<Document> documents) {
        String key = VECTOR_KEY_PREFIX + userId;
        try {
            List<DocEntry> entries = documents.stream()
                    .map(doc -> new DocEntry(doc.getId(), doc.getText(), doc.getMetadata()))
                    .collect(Collectors.toList());
            String json = objectMapper.writeValueAsString(entries);
            stringRedisTemplate.opsForValue().set(key, json, VECTOR_TTL_HOURS, TimeUnit.HOURS);
        } catch (Exception e) {
            log.warn("衣物向量索引写入 Redis 失败, userId={}: {}", userId, e.getMessage());
        }
    }

    /** 从 Redis 反序列化 Document 列表 */
    private List<Document> loadFromRedis(Long userId) {
        String key = VECTOR_KEY_PREFIX + userId;
        try {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (json == null || json.isEmpty()) {
                return null;
            }
            List<DocEntry> entries = objectMapper.readValue(json,
                    new TypeReference<List<DocEntry>>() {});
            if (entries.isEmpty()) {
                return Collections.emptyList(); // 空标记
            }
            return entries.stream()
                    .map(e -> new Document(e.id, e.text, e.metadata))
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("衣物向量索引从 Redis 读取失败, userId={}: {}", userId, e.getMessage());
            return null;
        }
    }

    /** 从数据库查询并同步到 Redis（增量索引的降级兜底：仅当 Redis 尚未初始化时调用） */
    private void syncRedisFromDb(Long userId) {
        try {
            saveToRedis(userId, buildDocumentsForUser(userId));
        } catch (Exception e) {
            log.warn("更新 Redis 衣物索引失败, userId={}: {}", userId, e.getMessage());
        }
    }

    /**
     * 增量更新单件衣物对应的 Redis 条目：仅加载现有 DocEntry 列表，替换/新增该条后写回，
     * 避免每次单件增改都全量读取 DB 并重新序列化全部衣物（DB 查询是最大开销，已从 O(N) 降为 O(1)）。
     * 仅当 Redis 尚未初始化（key 不存在）时降级为全量同步。
     */
    private void upsertEntryToRedis(Clothes clothes) {
        List<DocEntry> entries = loadEntriesFromRedis(clothes.getUserId());
        if (entries == null) {
            syncRedisFromDb(clothes.getUserId());
            return;
        }
        String docId = "clothes_" + clothes.getId();
        DocEntry entry = new DocEntry(docId, formatClothesText(clothes), buildMetadata(clothes));
        boolean replaced = false;
        for (int i = 0; i < entries.size(); i++) {
            if (docId.equals(entries.get(i).id)) {
                entries.set(i, entry);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            entries.add(entry);
        }
        saveEntries(clothes.getUserId(), entries);
    }

    /** 从 Redis 删除单件衣物的持久化条目（未初始化时降级全量同步） */
    private void removeEntryFromRedis(Long clothesId, Long userId) {
        List<DocEntry> entries = loadEntriesFromRedis(userId);
        if (entries == null) {
            syncRedisFromDb(userId);
            return;
        }
        String docId = "clothes_" + clothesId;
        entries.removeIf(e -> docId.equals(e.id));
        saveEntries(userId, entries);
    }

    /** 从 Redis 读取 DocEntry 列表；key 不存在返回 null（未初始化），空列表表示已初始化但无衣物 */
    private List<DocEntry> loadEntriesFromRedis(Long userId) {
        String key = VECTOR_KEY_PREFIX + userId;
        try {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (json == null) {
                return null;
            }
            return objectMapper.readValue(json, new TypeReference<List<DocEntry>>() {});
        } catch (Exception e) {
            log.warn("衣物向量索引从 Redis 读取失败, userId={}: {}", userId, e.getMessage());
            return null;
        }
    }

    /** 将 DocEntry 列表序列化写回 Redis（与 loadFromRedis 同格式、同时长） */
    private void saveEntries(Long userId, List<DocEntry> entries) {
        String key = VECTOR_KEY_PREFIX + userId;
        try {
            String json = objectMapper.writeValueAsString(entries);
            stringRedisTemplate.opsForValue().set(key, json, VECTOR_TTL_HOURS, TimeUnit.HOURS);
        } catch (Exception e) {
            log.warn("衣物向量索引写入 Redis 失败, userId={}: {}", userId, e.getMessage());
        }
    }

    // ===== 内部工具方法 =====

    /** 从数据库查询用户衣物并构建 Document 列表 */
    private List<Document> buildDocumentsForUser(Long userId) {
        List<Clothes> clothes = clothesService.lambdaQuery()
                .eq(Clothes::getUserId, userId)
                .list();
        return clothes.stream().map(this::toDocument).collect(Collectors.toList());
    }

    /** 单件衣物 → Document */
    private Document toDocument(Clothes c) {
        return new Document("clothes_" + c.getId(), formatClothesText(c), buildMetadata(c));
    }

    /** 将 Document 列表写入向量库并更新索引映射 + Redis */
    private void addToVectorStore(Long userId, List<Document> documents) {
        vectorStore.add(documents);
        indexedClothesMap.put(userId, extractClothesIds(documents));
        saveToRedis(userId, documents);
    }

    /** 删除用户旧的向量索引 */
    private void deleteOldDocuments(Long userId) {
        Set<Long> oldIds = indexedClothesMap.remove(userId);
        if (oldIds != null && !oldIds.isEmpty()) {
            List<String> oldDocIds = oldIds.stream()
                    .map(id -> "clothes_" + id)
                    .collect(Collectors.toList());
            try {
                vectorStore.delete(oldDocIds);
            } catch (Exception e) {
                log.warn("删除旧索引失败，继续重建: {}", e.getMessage());
            }
        }
    }

    /** 从 Document 列表的 metadata 中提取 clothesId 集合 */
    private static Set<Long> extractClothesIds(List<Document> documents) {
        return documents.stream()
                .map(doc -> {
                    Object cid = doc.getMetadata().get("clothesId");
                    return cid != null ? Long.valueOf(String.valueOf(cid)) : 0L;
                })
                .collect(Collectors.toSet());
    }

    /**
     * 格式化衣物为自然语言描述（用于向量化和注入 prompt）
     */
    private String formatClothesText(Clothes c) {
        StringBuilder sb = new StringBuilder();
        if (c.getColor() != null) sb.append("[").append(c.getColor()).append("] ");
        sb.append(c.getName());
        if (c.getCategory() != null) sb.append("，分类:").append(c.getCategory());
        if (c.getSeason() != null) sb.append("，季节:").append(c.getSeason());
        if (c.getMaterial() != null) sb.append("，材质:").append(c.getMaterial());
        if (c.getTags() != null && !c.getTags().isEmpty()) {
            sb.append("，标签:").append(String.join(",", c.getTags()));
        }
        if (c.getImage() != null) sb.append("，图片:").append(c.getImage());
        return sb.toString();
    }

    private Map<String, Object> buildMetadata(Clothes c) {
        Map<String, Object> meta = new HashMap<>();
        meta.put("userId", c.getUserId());
        meta.put("clothesId", c.getId());
        meta.put("category", c.getCategory());
        meta.put("season", c.getSeason());
        return meta;
    }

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
