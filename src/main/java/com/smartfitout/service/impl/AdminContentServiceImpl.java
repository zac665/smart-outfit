package com.smartfitout.service.impl;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.smartfitout.common.constant.ContentConstant;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.constant.RedisTimeConstant;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.exception.BusinessException;
import com.smartfitout.mapper.AdminContentMapper;
import com.smartfitout.pojo.dto.ContentDTO;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.Content;
import com.smartfitout.pojo.vo.ContentVO;
import com.smartfitout.service.AdminContentService;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class AdminContentServiceImpl extends ServiceImpl<AdminContentMapper, Content> implements AdminContentService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    private ObjectMapper objectMapper=new ObjectMapper().registerModule(new JavaTimeModule());

    private void evictCache(){
        String pattern=RedisKeyConstant.ADMIN_CONTENT_INFO_KEY+"*";
        Set<String> keys=stringRedisTemplate.keys(pattern);
        if(!keys.isEmpty()){
            stringRedisTemplate.delete(keys);
        }
    }

    /**
     * 清除用户端广场列表缓存（fitout:content:*），管理端操作后需同步失效
     */
    private void evictUserContentCache() {
        String pattern = RedisKeyConstant.CONTENT_INFO_KEY + "*";
        Set<String> keys = stringRedisTemplate.keys(pattern);
        if (!keys.isEmpty()) {
            stringRedisTemplate.delete(keys);
        }
    }

    /**
     * 清除内容详情缓存（fitout:content:detail:ID{id}）
     */
    private void evictDetailCache(Long contentId) {
        String detailKey = RedisKeyConstant.CONTENT_DETAIL_KEY + contentId;
        stringRedisTemplate.delete(detailKey);
    }

    /**
     * 清除穿搭广场内容 RAG 缓存（fitout:ai:rag:*）。
     * 内容创建/更新/删除/发布/下架会改变 RAG 检索结果，必须失效，否则 AI 对话仍引用旧内容。
     * 用 SCAN 而非 keys() 遍历，避免在生产大库上阻塞 Redis。
     */
    private void evictRagCache() {
        String pattern = RedisKeyConstant.AI_RAG_CONTEXT_KEY + "*";
        try {
            Set<String> keys = stringRedisTemplate.execute((RedisCallback<Set<String>>) connection -> {
                Set<String> result = new HashSet<>();
                ScanOptions options = ScanOptions.scanOptions().match(pattern).count(100).build();
                try (Cursor<byte[]> cursor = connection.scan(options)) {
                    while (cursor.hasNext()) {
                        result.add(new String(cursor.next(), StandardCharsets.UTF_8));
                    }
                }
                return result;
            });
            if (keys != null && !keys.isEmpty()) {
                stringRedisTemplate.delete(keys);
            }
        } catch (Exception e) {
            log.warn("RAG缓存清除失败（忽略）: {}", e.getMessage());
        }
    }

    @Value("${upload.content-dir}")
    private String contentDir;

    @Value("${upload.content-url-prefix}")
    private String contentUrlPrefix;

    @Override
    public Result getAdminContentList(ContentDTO contentDTO) {
        Long userId = UserContext.getUserId();
        if(userId == null){
            throw new BusinessException("用户未登录");
        }
        Page<Content> page=contentDTO.toMPPage(new OrderItem().setColumn("updated_at").setAsc(false));
        String contentKey= RedisKeyConstant.ADMIN_CONTENT_INFO_KEY+contentDTO.buildAdminKey();
        String cacheContent=stringRedisTemplate.opsForValue().get(contentKey);
        if(cacheContent != null){
            try{
                PageDTO<ContentVO> cachedPage= objectMapper.readValue(cacheContent,
                        new TypeReference<PageDTO<ContentVO>>(){});
                return Result.ok(cachedPage);
            }catch (Exception e){
                evictCache();
                throw new BusinessException("缓存数据解析失败,已清除缓存");
            }
        }
        page=query()
                .like(StrUtil.isNotBlank(contentDTO.getTitle()), "title", contentDTO.getTitle())
                .eq(StrUtil.isNotBlank(contentDTO.getCategory()), "category", contentDTO.getCategory())
                .eq(StrUtil.isNotBlank(contentDTO.getStatus()), "status", contentDTO.getStatus())
                .page(page);
        if(page.getRecords().isEmpty()){
            return Result.ok(new PageDTO<ContentVO>());
        }
        PageDTO<ContentVO> pageDTO = PageDTO.of(page, ContentVO.class);
        try{
            int ttl= RedisTimeConstant.CONTENT_LIST_EXPIRE_TIME
                    + ThreadLocalRandom.current().nextInt(RedisTimeConstant.OFFSET_TIME);
            stringRedisTemplate.opsForValue().set(contentKey, objectMapper.writeValueAsString(pageDTO),
                    ttl, TimeUnit.SECONDS);
        }catch (Exception e){
            evictCache();
            throw new BusinessException("缓存数据失败,已清除缓存");
        }
        return Result.ok(pageDTO);
    }

    @Override
    public Result createContent(ContentDTO contentDTO) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = new Content();
        String category = contentDTO.getCategory();
        if (StrUtil.isBlank(category)) {
            throw new BusinessException("分类不能为空");
        }
        BeanUtils.copyProperties(contentDTO, content);
        content.setAuthor(contentDTO.getAuthor());
        content.setStatus(ContentConstant.PUBLISHED);
        content.setCreatedAt(LocalDateTime.now());
        content.setUpdatedAt(LocalDateTime.now());
        save(content);
        evictCache();
        evictUserContentCache();
        evictRagCache();

        return Result.ok();
    }

    @Override
    public Result updateContent(ContentDTO contentDTO) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = query().eq("id", contentDTO.getId()).one();
        if (content == null) {
            throw new BusinessException("内容不存在");
        }
        // 更新允许修改的字段
        if (StrUtil.isNotBlank(contentDTO.getTitle())) {
            content.setTitle(contentDTO.getTitle());
        }
        if (StrUtil.isNotBlank(contentDTO.getCategory())) {
            content.setCategory(contentDTO.getCategory());
        }
        if (contentDTO.getCover() != null && !contentDTO.getCover().equals(content.getCover())) {
            // 封面变更，删除旧封面图片
            deleteCoverImage(content.getCover());
            content.setCover(contentDTO.getCover());
        }
        if (contentDTO.getTags() != null) {
            content.setTags(contentDTO.getTags());
        }
        if (StrUtil.isBlank(contentDTO.getAuthor())) {
            throw new BusinessException("作者不能为空");
        }
        content.setAuthor(contentDTO.getAuthor());
        if (contentDTO.getContent() != null) {
            content.setContent(contentDTO.getContent());
        }
        if (contentDTO.getSummary() != null) {
            content.setSummary(contentDTO.getSummary());
        }
        content.setUpdatedAt(LocalDateTime.now());
        updateById(content);
        evictCache();
        evictUserContentCache();
        evictDetailCache(contentDTO.getId());
        evictRagCache();
        return Result.ok();
    }

    private void deleteCoverImage(String cover) {
        if (cover != null && cover.startsWith(contentUrlPrefix)) {
            String filename = cover.substring(contentUrlPrefix.length());
            File file = new File(contentDir,filename);
            if (file.exists()) {
                file.delete();
            }
        }
    }

    @Override
    public Result deleteContent(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = query().eq("id", id).one();
        if (content == null) {
            throw new BusinessException("内容不存在");
        }
        // 删除封面图片
        deleteCoverImage(content.getCover());
        removeById(id);
        evictCache();
        evictUserContentCache();
        evictDetailCache(id);
        evictRagCache();
        return Result.ok();
    }

    @Override
    public Result publishContent(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = query().eq("id", id).one();
        if (content == null) {
            throw new BusinessException("内容不存在");
        }
        if (content.getStatus().equals(ContentConstant.ARCHIVED)){
            content.setStatus(ContentConstant.PUBLISHED);
        }else {
            throw new BusinessException("内容已发布");
        }
        updateById(content);
        evictCache();
        evictUserContentCache();
        evictDetailCache(id);
        evictRagCache();

        return Result.ok();
    }

    @Override
    public Result unpublishContent(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = query().eq("id", id).one();
        if (content == null) {
            throw new BusinessException("内容不存在");
        }
        if (content.getStatus().equals(ContentConstant.PUBLISHED)) {
            content.setStatus(ContentConstant.ARCHIVED);
        }else{
            throw new BusinessException("内容已下架");
        }
        updateById(content);
        evictCache();
        evictUserContentCache();
        evictDetailCache(id);
        evictRagCache();

        return Result.ok();
    }
}
