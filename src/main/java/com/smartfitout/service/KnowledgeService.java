package com.smartfitout.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.KnowledgeDTO;
import com.smartfitout.pojo.entity.FashionKnowledge;

public interface KnowledgeService extends IService<FashionKnowledge> {

    /**
     * 分页查询知识库列表
     */
    Result getKnowledgeList(KnowledgeDTO dto);

    /**
     * 新增知识条目
     */
    Result createKnowledge(KnowledgeDTO dto);

    /**
     * 更新知识条目
     */
    Result updateKnowledge(KnowledgeDTO dto);

    /**
     * 删除知识条目
     */
    Result deleteKnowledge(Long id);

    /**
     * 批量删除知识条目
     */
    Result batchDeleteKnowledge(java.util.List<Long> ids);

    /**
     * 重建知识库向量索引（管理端修改知识后触发）
     */
    Result rebuildVectorIndex();
}
