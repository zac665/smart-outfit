package com.smartfitout.service;

import com.smartfitout.pojo.entity.Clothes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 衣柜 RAG 向量检索服务
 * - 将用户衣物转为文本描述，写入 VectorStore（内存版 SimpleVectorStore）
 * - 根据用户问题自动检索最相关的衣物条目
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ClothesRagService {

    private final VectorStore vectorStore;
    private final ClothesService clothesService;

    /** 记录每个用户已索引的衣物 ID 集合，避免重复索引 */
    private final Map<Long, Set<Long>> indexedClothesMap = new ConcurrentHashMap<>();

    /**
     * 索引指定用户的所有衣物到向量库
     * 按需调用（首次 RAG 查询时自动触发）
     */
    public void indexUserClothes(Long userId) {
        List<Clothes> clothes = clothesService.lambdaQuery()
                .eq(Clothes::getUserId, userId)
                .list();

        if (clothes.isEmpty()) {
            log.debug("用户 {} 无衣物数据，跳过索引", userId);
            return;
        }

        List<Document> documents = clothes.stream()
                .map(c -> new Document(
                        buildClothesId(c),
                        formatClothesText(c),
                        buildMetadata(c)
                ))
                .collect(Collectors.toList());

        vectorStore.add(documents);
        indexedClothesMap.put(userId,
                clothes.stream().map(Clothes::getId).collect(Collectors.toSet()));
        log.info("用户 {} 已索引 {} 件衣物", userId, documents.size());
    }

    /**
     * 根据用户问题，向量检索最相关的衣物描述
     * @param query 用户问题
     * @param userId 用户ID
     * @param topK 返回条数
     * @return 衣物描述文本列表
     */
    public List<String> searchRelevantClothes(String query, Long userId, int topK) {
        // 首次查询时自动索引
        if (!indexedClothesMap.containsKey(userId)) {
            indexUserClothes(userId);
        }

        if (indexedClothesMap.getOrDefault(userId, Collections.emptySet()).isEmpty()) {
            return Collections.emptyList();
        }

        // 向量相似度检索
        List<Document> results = vectorStore.similaritySearch(
                SearchRequest.builder()
                        .query(query)
                        .topK(topK)
                        .similarityThreshold(0.3)
                        .build()
        );

        return results.stream()
                .map(Document::getText)
                .collect(Collectors.toList());
    }

    /**
     * 增量索引：新增或更新单件衣物
     */
    public void indexSingleClothes(Clothes clothes) {
        Document doc = new Document(
                buildClothesId(clothes),
                formatClothesText(clothes),
                buildMetadata(clothes)
        );
        vectorStore.add(Collections.singletonList(doc));

        indexedClothesMap
                .computeIfAbsent(clothes.getUserId(), k -> new HashSet<>())
                .add(clothes.getId());
    }

    /**
     * 删除衣物索引
     */
    public void removeClothesIndex(Long clothesId, Long userId) {
        String docId = "clothes_" + clothesId;
        vectorStore.delete(Collections.singletonList(docId));
        Set<Long> indexed = indexedClothesMap.get(userId);
        if (indexed != null) {
            indexed.remove(clothesId);
        }
    }

    /**
     * 重新索引用户全部衣物（衣物增删改后调用）
     */
    public void reindexUserClothes(Long userId) {
        indexedClothesMap.remove(userId);
        indexUserClothes(userId);
    }

    // ===== 内部工具方法 =====

    private String buildClothesId(Clothes c) {
        return "clothes_" + c.getId();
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
}
