package com.smartfitout.aiservice;

import java.util.List;

/**
 * 穿搭知识库 RAG 向量检索服务接口
 * - 管理全局穿搭知识（色彩理论、体型指南、场景着装、面料保养等）
 * - 启动时从 JSON 资源文件加载知识条目，向量化后写入独立 VectorStore
 * - Document 列表持久化到 Redis，重启后自动恢复（无需重新调用 Embedding API）
 * - 根据用户问题语义召回最相关的知识片段，注入 prompt 增强回答质量
 */
public interface FashionKnowledgeRagService {

    /**
     * 根据用户问题，语义检索最相关的穿搭知识片段
     * @param query 用户问题
     * @param topK 返回条数
     * @return 知识片段文本列表
     */
    List<String> searchRelevantKnowledge(String query, int topK);

    /**
     * 重新加载知识库：从 JSON 资源文件读取全部知识条目，重建向量索引
     * 适用于知识库内容更新后手动触发
     */
    void reloadKnowledgeBase();

    /**
     * 获取当前已索引的知识条目数量
     */
    int getIndexedCount();
}
