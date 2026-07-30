package com.smartfitout.controller.admin;

import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.dto.KnowledgeDTO;
import com.smartfitout.service.KnowledgeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 管理员后台 - 知识库管理
 * 管理穿搭知识库条目（色彩理论、体型指南、场景着装、面料保养等）
 * 修改后可触发向量索引重建，使 AI 对话 RAG 检索使用最新知识
 */
@RestController
@RequestMapping("/admin/knowledge")
@Slf4j
public class AdminKnowledgeController {

    @Autowired
    private KnowledgeService knowledgeService;

    /**
     * 分页查询知识库列表
     */
    @GetMapping("/list")
    public Result getKnowledgeList(KnowledgeDTO dto) {
        return knowledgeService.getKnowledgeList(dto);
    }

    /**
     * 新增知识条目
     */
    @PostMapping
    public Result createKnowledge(@RequestBody KnowledgeDTO dto) {
        return knowledgeService.createKnowledge(dto);
    }

    /**
     * 更新知识条目
     */
    @PutMapping
    public Result updateKnowledge(@RequestBody KnowledgeDTO dto) {
        return knowledgeService.updateKnowledge(dto);
    }

    /**
     * 删除知识条目
     */
    @DeleteMapping("/{id}")
    public Result deleteKnowledge(@PathVariable Long id) {
        return knowledgeService.deleteKnowledge(id);
    }

    /**
     * 批量删除知识条目
     */
    @DeleteMapping("/batch")
    public Result batchDeleteKnowledge(@RequestBody List<Long> ids) {
        return knowledgeService.batchDeleteKnowledge(ids);
    }

    /**
     * 重建知识库向量索引
     * 管理端修改知识内容后调用此接口，使 AI 对话使用最新知识
     */
    @PostMapping("/rebuild-index")
    public Result rebuildIndex() {
        return knowledgeService.rebuildVectorIndex();
    }
}
