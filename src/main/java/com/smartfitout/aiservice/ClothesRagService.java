package com.smartfitout.aiservice;

import com.smartfitout.pojo.entity.Clothes;

import java.util.List;

/**
 * 衣柜 RAG 向量检索服务接口
 * - 将用户衣物转为文本描述，写入向量库（内存向量检索）
 * - Document 列表同步持久化到 Redis，重启后自动恢复
 * - 根据用户问题自动检索最相关的衣物条目，按 userId 过滤防止跨用户检索
 */
public interface ClothesRagService {

    /**
     * 根据用户问题，向量检索最相关的衣物描述
     * @param query 用户问题
     * @param userId 用户ID
     * @param topK 返回条数
     * @return 衣物描述文本列表
     */
    List<String> searchRelevantClothes(String query, Long userId, int topK);

    /**
     * 索引指定用户的所有衣物到向量库
     * 优先从 Redis 恢复，Redis 无数据时从数据库查询并写入 Redis
     * @param userId 用户ID
     */
    void indexUserClothes(Long userId);

    /**
     * 增量索引：新增单件衣物
     * @param clothes 衣物实体
     */
    void indexSingleClothes(Clothes clothes);

    /**
     * 删除衣物索引
     * @param clothesId 衣物ID
     * @param userId 用户ID
     */
    void removeClothesIndex(Long clothesId, Long userId);

    /**
     * 增量更新单件衣物索引（更新衣物时调用，避免全量重建）
     * @param clothes 衣物实体
     */
    void updateSingleClothesIndex(Clothes clothes);

    /**
     * 重新索引用户全部衣物（衣物增删改后调用）
     * @param userId 用户ID
     */
    void reindexUserClothes(Long userId);
}
