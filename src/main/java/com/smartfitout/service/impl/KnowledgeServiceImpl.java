package com.smartfitout.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.smartfitout.aiservice.FashionKnowledgeRagService;
import com.smartfitout.common.result.Result;
import com.smartfitout.mapper.KnowledgeMapper;
import com.smartfitout.pojo.dto.KnowledgeDTO;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.FashionKnowledge;
import com.smartfitout.pojo.vo.KnowledgeVO;
import com.smartfitout.service.KnowledgeService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
public class KnowledgeServiceImpl extends ServiceImpl<KnowledgeMapper, FashionKnowledge>
        implements KnowledgeService {

    @Autowired
    private FashionKnowledgeRagService fashionKnowledgeRagService;

    @Override
    public Result getKnowledgeList(KnowledgeDTO dto) {
        Page<FashionKnowledge> page = dto.toMPPage(
                new OrderItem().setColumn("sort").setAsc(true),
                new OrderItem().setColumn("updated_at").setAsc(false)
        );
        page = lambdaQuery()
                .like(StrUtil.isNotBlank(dto.getTitle()), FashionKnowledge::getTitle, dto.getTitle())
                .eq(StrUtil.isNotBlank(dto.getCategory()), FashionKnowledge::getCategory, dto.getCategory())
                .eq(StrUtil.isNotBlank(dto.getStatus()), FashionKnowledge::getStatus, dto.getStatus())
                .page(page);
        if (page.getRecords().isEmpty()) {
            return Result.ok(new PageDTO<KnowledgeVO>());
        }
        PageDTO<KnowledgeVO> pageDTO = PageDTO.of(page, KnowledgeVO.class);
        return Result.ok(pageDTO);
    }

    @Override
    public Result createKnowledge(KnowledgeDTO dto) {
        if (StrUtil.isBlank(dto.getTitle())) {
            return Result.fail("知识标题不能为空");
        }
        if (StrUtil.isBlank(dto.getContent())) {
            return Result.fail("知识内容不能为空");
        }
        if (StrUtil.isBlank(dto.getCategory())) {
            return Result.fail("知识分类不能为空");
        }
        FashionKnowledge knowledge = new FashionKnowledge();
        knowledge.setCategory(dto.getCategory());
        knowledge.setTitle(dto.getTitle());
        knowledge.setContent(dto.getContent());
        knowledge.setKeywords(dto.getKeywords());
        knowledge.setStatus(dto.getStatus() != null ? dto.getStatus() : "active");
        knowledge.setSort(dto.getSort() != null ? dto.getSort() : 0);
        knowledge.setCreatedAt(LocalDateTime.now());
        knowledge.setUpdatedAt(LocalDateTime.now());
        save(knowledge);
        log.info("[知识库] 新增知识条目: id={}, title={}", knowledge.getId(), knowledge.getTitle());
        return Result.ok();
    }

    @Override
    public Result updateKnowledge(KnowledgeDTO dto) {
        if (dto.getId() == null) {
            return Result.fail("知识ID不能为空");
        }
        FashionKnowledge existing = getById(dto.getId());
        if (existing == null) {
            return Result.fail("知识条目不存在");
        }
        if (StrUtil.isNotBlank(dto.getCategory())) {
            existing.setCategory(dto.getCategory());
        }
        if (StrUtil.isNotBlank(dto.getTitle())) {
            existing.setTitle(dto.getTitle());
        }
        if (StrUtil.isNotBlank(dto.getContent())) {
            existing.setContent(dto.getContent());
        }
        if (dto.getKeywords() != null) {
            existing.setKeywords(dto.getKeywords());
        }
        if (StrUtil.isNotBlank(dto.getStatus())) {
            existing.setStatus(dto.getStatus());
        }
        if (dto.getSort() != null) {
            existing.setSort(dto.getSort());
        }
        existing.setUpdatedAt(LocalDateTime.now());
        updateById(existing);
        log.info("[知识库] 更新知识条目: id={}", dto.getId());
        return Result.ok();
    }

    @Override
    public Result deleteKnowledge(Long id) {
        FashionKnowledge existing = getById(id);
        if (existing == null) {
            return Result.fail("知识条目不存在");
        }
        removeById(id);
        log.info("[知识库] 删除知识条目: id={}", id);
        return Result.ok();
    }

    @Override
    public Result batchDeleteKnowledge(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Result.fail("请选择要删除的条目");
        }
        removeByIds(ids);
        log.info("[知识库] 批量删除知识条目: ids={}", ids);
        return Result.ok();
    }

    @Override
    public Result rebuildVectorIndex() {
        try {
            fashionKnowledgeRagService.reloadKnowledgeBase();
            int count = fashionKnowledgeRagService.getIndexedCount();
            log.info("[知识库] 向量索引重建完成，共 {} 条", count);
            return Result.ok("知识库索引重建成功，共索引 " + count + " 条知识");
        } catch (Exception e) {
            log.error("[知识库] 向量索引重建失败", e);
            return Result.fail("索引重建失败: " + e.getMessage());
        }
    }
}
