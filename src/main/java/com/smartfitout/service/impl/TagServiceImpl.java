package com.smartfitout.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.NumberUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.constant.RedisTimeConstant;
import com.smartfitout.common.constant.TagConstant;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.exception.BusinessException;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.dto.TagDTO;
import com.smartfitout.pojo.entity.Tag;
import com.smartfitout.pojo.vo.TagVO;
import com.smartfitout.service.TagService;
import com.smartfitout.mapper.TagMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * @author 沈浩冬
 * @description 针对表【tag(标签表)】的数据库操作Service实现
 * @createDate 2026-07-16 15:56:58
 */
@Slf4j
@Service
public class TagServiceImpl extends ServiceImpl<TagMapper, Tag>
        implements TagService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    private void evictCache() {
        String pattern = RedisKeyConstant.TAG_INFO_KEY + "*";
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
            log.warn("标签缓存清除失败（忽略）: {}", e.getMessage());
        }
    }

    @Override
    public Result getTagList(TagDTO tagDTO) {
        if (UserContext.getUserId() == null) {
            throw new BusinessException("用户未登录");
        }
        Page<Tag> page = tagDTO.toMPPage(new OrderItem().setColumn("sort").setAsc(true));
        String tagKey = RedisKeyConstant.TAG_INFO_KEY + tagDTO.buildKey();
        String cacheTag = stringRedisTemplate.opsForValue().get(tagKey);
        if (cacheTag != null) {
            try {
                return Result.ok(objectMapper.readValue(cacheTag, PageDTO.class));
            } catch (JsonProcessingException e) {
                evictCache();
                throw new BusinessException("缓存数据解析失败,已清理");
            }
        }
        page = query().eq(StrUtil.isNotBlank(tagDTO.getGroupName()), "group_name", tagDTO.getGroupName())
                .eq(StrUtil.isNotBlank(tagDTO.getStatus()), "status", tagDTO.getStatus())
                .like(StrUtil.isNotBlank(tagDTO.getName()), "name", tagDTO.getName())
                .page(page);
        //无内容直接返回,不加缓存
        if (page.getRecords().isEmpty()) {
            return Result.ok(new PageDTO<>());
        }
        PageDTO<TagVO> pageDTO = PageDTO.of(page, TagVO.class);
        try {
            int ttl = RedisTimeConstant.TAG_LIST_EXPIRE_TIME
                    + ThreadLocalRandom.current().nextInt(RedisTimeConstant.OFFSET_TIME);
            stringRedisTemplate.opsForValue().set(tagKey, objectMapper.writeValueAsString(pageDTO), ttl, TimeUnit.SECONDS);
        } catch (JsonProcessingException e) {
            throw new BusinessException("缓存数据写入失败");
        }

        return Result.ok(pageDTO);
    }

    @Override
    public Result createTag(TagDTO tagDTO) {
        if (UserContext.getUserId() == null) {
            throw new BusinessException("用户未登录");
        }
        Tag tag = new Tag();
        String name = tagDTO.getName();
        if (StrUtil.isBlank(name)) {
            throw new BusinessException("标签名不能为空");
        }
        if (query().eq("name", name).one() != null) {
            throw new BusinessException("标签名已存在");
        }
        tag.setName(tagDTO.getName());
        String groupName = tagDTO.getGroupName();
        if (StrUtil.isBlank(groupName)) {
            throw new BusinessException("标签组名不能为空");
        }
        tag.setGroupName(tagDTO.getGroupName());
        if (StrUtil.isNotBlank(tagDTO.getColor())) {
            tag.setColor(tagDTO.getColor());
        }
        if (NumberUtil.isNumber(String.valueOf(tagDTO.getSort()))) {
            tag.setSort(tagDTO.getSort());
        }
        if (StrUtil.isNotBlank(tagDTO.getDescription())) {
            tag.setDescription(tagDTO.getDescription());
        }
        tag.setStatus(TagConstant.STATUS_ACTIVE);
        save(tag);
        //清理缓存
        evictCache();
        return Result.ok();
    }

    @Override
    public Result updateTag(TagDTO tagDTO) {
        if (UserContext.getUserId() == null) {
            throw new BusinessException("用户未登录");
        }
        Long id = tagDTO.getId();
        if (id == null) {
            throw new BusinessException("标签id为空");
        }
        Tag tag = query().eq("id", id).one();
        if (tag == null) {
            throw new BusinessException("标签不存在");
        }
        if(StrUtil.isNotBlank(tagDTO.getStatus())){
            tag.setStatus(tagDTO.getStatus());
            updateById(tag);
            evictCache();
            return Result.ok();
        }
        if (StrUtil.isBlank(tagDTO.getName())) {
            throw new BusinessException("标签名不能为空");
        }
        tag.setName(tagDTO.getName());
        if (StrUtil.isBlank(tagDTO.getGroupName())) {
            throw new BusinessException("标签组名不能为空");
        }
        tag.setGroupName(tagDTO.getGroupName());
        if (StrUtil.isNotBlank(tagDTO.getColor())) {
            tag.setColor(tagDTO.getColor());
        }
        if (NumberUtil.isNumber(String.valueOf(tagDTO.getSort()))) {
            tag.setSort(tagDTO.getSort());
        }
        tag.setDescription(tagDTO.getDescription());
        if(StrUtil.isNotBlank(tagDTO.getStatus())){
            tag.setStatus(tagDTO.getStatus());
        }
        updateById(tag);
        //清理缓存
        evictCache();
        return Result.ok();
    }
    @Override
    public Result deleteTag(Long id) {
        if (id == null) {
            throw new BusinessException("标签id为空");
        }
        Tag tag = query().eq("id", id).one();
        if (tag == null) {
            throw new BusinessException("标签不存在");
        }
        removeById(id);
        //清理缓存
        evictCache();
        return Result.ok();
    }

    @Override
    public Result deleteBatchTag(List<Long> ids) {
        if(CollUtil.isEmpty(ids)){
            throw new BusinessException("标签id列表为空");
        }
        remove(query().in("id", ids).getWrapper());
        evictCache();
        return Result.ok();
    }
}




