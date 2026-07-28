package com.smartfitout.service.impl;

import cn.hutool.core.util.StrUtil;
import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartfitout.common.constant.ContentConstant;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.constant.RedisTimeConstant;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.TagUtil;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.exception.BusinessException;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.Content;
import com.smartfitout.pojo.dto.ContentDTO;
import com.smartfitout.pojo.vo.ContentVO;
import com.smartfitout.service.ContentService;
import com.smartfitout.mapper.ContentMapper;
import com.smartfitout.service.UserService;
import com.smartfitout.config.RabbitConfig;
import com.smartfitout.pojo.dto.LikeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;

/**
 * @author 沈浩冬
 * @description 针对表【content(内容管理表)】的数据库操作Service实现
 * @createDate 2026-07-16 15:56:58
 */
@Service
@Slf4j
public class ContentServiceImpl extends ServiceImpl<ContentMapper, Content>
        implements ContentService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private UserService userService;
    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    private static final DefaultRedisScript<Long> LIKE_SCRIPT;
    static {
        LIKE_SCRIPT = new DefaultRedisScript<>();
        LIKE_SCRIPT.setResultType(Long.class);
        LIKE_SCRIPT.setLocation(new ClassPathResource("lua/content_like.lua"));
    }

    @Value("${upload.content-dir:./uploads/content/}")
    private String contentDir;

    @Value("${upload.content-url-prefix:/uploads/content/}")
    private String contentUrlPrefix;

    private void evictCache() {
        String pattern = RedisKeyConstant.CONTENT_INFO_KEY + "*";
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
            log.warn("内容缓存清除失败（忽略）: {}", e.getMessage());
        }
    }

    /**
     * 清除穿搭广场内容 RAG 缓存（fitout:ai:rag:*）。
     * 内容发布/更新/删除会改变 RAG 检索结果，必须失效，否则 AI 对话仍引用旧内容。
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
            log.warn("RAG缓存清除失败（忽略）");
        }
    }

    private void evictDetailCache(Long id) {
        String detailKey = RedisKeyConstant.CONTENT_DETAIL_KEY + id;
        stringRedisTemplate.delete(detailKey);
    }

    /**
     * 删除内容封面图片文件
     */
    private void deleteCoverImage(String coverUrl) {
        if (coverUrl != null && coverUrl.startsWith(contentUrlPrefix)) {
            String filename = coverUrl.substring(contentUrlPrefix.length());
            File file = new File(contentDir, filename);
            if (file.exists()) {
                file.delete();
            }
        }
    }

    @Override
    public Result getOutfitSquareList(ContentDTO contentDTO) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Page<Content> page = contentDTO.toMPPage(new OrderItem().setColumn("updated_at").setAsc(false));
        String contentKey = RedisKeyConstant.CONTENT_INFO_KEY + contentDTO.buildKey();
        String cacheContent = stringRedisTemplate.opsForValue().get(contentKey);
        if (cacheContent != null) {
            try {
                PageDTO<ContentVO> cachedPage = objectMapper.readValue(cacheContent, new TypeReference<>() {
                });
                fillLikedStatus(cachedPage.getList(), userId);
                return Result.ok(cachedPage);
            } catch (Exception e) {
                evictCache();
                throw new BusinessException("缓存数据解析失败,已清除缓存");
            }
        }
        List<String> tags = contentDTO.getTags();
        tags = TagUtil.cleanTags(tags);
        String jsonTags = JSON.toJSONString(tags);
        //WHERE (JSON_CONTAINS(tags, '"tag1"') OR JSON_CONTAINS(tags, '"tag2"'))
        page = query()
                .eq("status", ContentConstant.PUBLISHED)
                .eq(StrUtil.isNotBlank(contentDTO.getCategory()), "category", contentDTO.getCategory())
                .and(!tags.isEmpty(), w -> w.apply("JSON_CONTAINS(tags, {0})", jsonTags))
                .page(page);
        if (page.getRecords().isEmpty()) {
            return Result.ok(new PageDTO<ContentVO>());
        }
        PageDTO<ContentVO> pageDTO = PageDTO.of(page, ContentVO.class);
        fillLikedStatus(pageDTO.getList(), userId);
        try {
            int ttl = RedisTimeConstant.CONTENT_LIST_EXPIRE_TIME
                    + ThreadLocalRandom.current().nextInt(RedisTimeConstant.OFFSET_TIME);
            stringRedisTemplate.opsForValue().set(contentKey, objectMapper.writeValueAsString(pageDTO),
                    ttl, TimeUnit.SECONDS);
        } catch (Exception e) {
            evictCache();
            throw new BusinessException("缓存数据写入失败,已清除缓存");
        }
        return Result.ok(pageDTO);
    }

    @Override
    public Result publishContent(ContentDTO contentDTO) {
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
        com.smartfitout.pojo.entity.User user = userService.query().eq("id", userId).one();
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        content.setAuthor(user.getNickname());
        content.setUserId(userId);
        content.setStatus(ContentConstant.PUBLISHED);
        content.setCreatedAt(LocalDateTime.now());
        content.setUpdatedAt(LocalDateTime.now());
        save(content);
        evictCache();
        evictRagCache();

        return Result.ok();
    }

    @Override
    public Result uploadContentCover(MultipartFile file) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (file == null || file.isEmpty()) {
            throw new BusinessException("请选择图片文件");
        }
        // 校验文件类型
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BusinessException("仅支持图片文件");
        }
        // 校验文件大小（最大 5MB）
        if (file.getSize() > 5 * 1024 * 1024) {
            throw new BusinessException("图片大小不能超过5MB");
        }
        String originalFilename = file.getOriginalFilename();
        String ext = "";//文件扩展名
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        String newFilename = userId + "_" + UUID.randomUUID().toString().substring(0, 8) + ext;
        File dir = new File(contentDir);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File dest = new File(dir, newFilename);
        try {
            file.transferTo(dest.toPath());
        } catch (IOException e) {
            throw new BusinessException("上传图片失败");
        }
        String imageUrl = contentUrlPrefix + newFilename;

        return Result.ok(Map.of("url", imageUrl));
    }

    @Override
    public Result likeContent(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = query().eq("id", id).one();
        if (content == null){
            throw new BusinessException("内容不存在");
        }
        //Lua脚本防止重复点赞
        String likeSetKey = RedisKeyConstant.CONTENT_LIKE_KEY + id;
        String likeKey = RedisKeyConstant.CONTENT_LIKE_COUNT_KEY + id;
        // 原子初始化点赞计数（setIfAbsent 本身即原子，无需先 get 判断）
        stringRedisTemplate.opsForValue().setIfAbsent(likeKey, String.valueOf(content.getLikes()),
                RedisTimeConstant.CONTENT_LIKE_SET_EXPIRE_TIME, TimeUnit.SECONDS);
        //1点赞成功，0取消点赞成功
        Long likeResult = stringRedisTemplate.execute(LIKE_SCRIPT, List.of(likeSetKey, likeKey),
                String.valueOf(userId), String.valueOf(RedisTimeConstant.CONTENT_LIKE_SET_EXPIRE_TIME));
        if (likeResult != null && likeResult == 1L) {
            // 发送MQ消息异步更新DB
            rabbitTemplate.convertAndSend(RabbitConfig.CONTENT_LIKE_EXCHANGE,
                    RabbitConfig.CONTENT_LIKE_ROUTING_KEY, new LikeMessage(id, 1));
        } else if (likeResult != null && likeResult == 0L) {
            // 发送MQ消息异步更新DB
            rabbitTemplate.convertAndSend(RabbitConfig.CONTENT_LIKE_EXCHANGE,
                    RabbitConfig.CONTENT_LIKE_ROUTING_KEY, new LikeMessage(id, -1));
        }
        return Result.ok();
    }

    /**
     * 填充用户点赞状态
     */
    private void fillLikedStatus(List<ContentVO> voList, Long userId) {
        if (voList == null || voList.isEmpty() || userId == null) return;
        for (ContentVO vo : voList) {
            String likeSetKey = RedisKeyConstant.CONTENT_LIKE_KEY + vo.getId();
            Boolean isMember = stringRedisTemplate.opsForSet().isMember(likeSetKey, String.valueOf(userId));
            vo.setLiked(Boolean.TRUE.equals(isMember));
        }
    }

    @Override
    public Result getMyContentList(ContentDTO contentDTO) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Page<Content> page = contentDTO.toMPPage(new OrderItem().setColumn("updated_at").setAsc(false));
        page = query()
                .eq("user_id", userId)
                .eq("status", ContentConstant.PUBLISHED)
                .page(page);
        if (page.getRecords().isEmpty()) {
            return Result.ok(new PageDTO<ContentVO>());
        }
        PageDTO<ContentVO> pageDTO = PageDTO.of(page, ContentVO.class);
        fillLikedStatus(pageDTO.getList(), userId);
        return Result.ok(pageDTO);
    }

    @Override
    public Result deleteMyContent(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = query().eq("id", id).one();
        if (content == null) {
            throw new BusinessException("内容不存在");
        }
        if (!userId.equals(content.getUserId())) {
            throw new BusinessException("无权删除他人发布的内容");
        }
        // 删除封面图片
        deleteCoverImage(content.getCover());
        removeById(id);
        evictCache();
        evictDetailCache(id);
        evictRagCache();
        return Result.ok();
    }

    @Override
    public Result batchDeleteMyContent(java.util.List<Long> ids) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if (ids == null || ids.isEmpty()) {
            return Result.fail("请选择要删除的内容");
        }
        // 查询属于当前用户的内容
        java.util.List<Content> contents = query().in("id", ids).eq("user_id", userId).list();
        if (contents.isEmpty()) {
            return Result.fail("未找到可删除的内容");
        }
        // 删除封面图片
        for (Content c : contents) {
            deleteCoverImage(c.getCover());
            evictDetailCache(c.getId());
        }
        removeByIds(contents.stream().map(Content::getId).toList());
        evictCache();
        evictRagCache();
        return Result.ok("成功删除 " + contents.size() + " 条内容");
    }

    @Override
    public Result updateMyContent(ContentDTO contentDTO) {
        Long userId = UserContext.getUserId();
        Long id = contentDTO.getId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        Content content = query().eq("id", id).one();
        if (content == null) {
            throw new BusinessException("内容不存在");
        }
        if (!userId.equals(content.getUserId())) {
            throw new BusinessException("无权修改他人发布的内容");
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
        if (contentDTO.getContent() != null) {
            content.setContent(contentDTO.getContent());
        }
        if (contentDTO.getSummary() != null) {
            content.setSummary(contentDTO.getSummary());
        }
        content.setUpdatedAt(LocalDateTime.now());
        updateById(content);
        evictCache();
        evictDetailCache(id);
        evictRagCache();
        return Result.ok();
    }

    @Override
    public Result getContentDetail(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        String detailKey = RedisKeyConstant.CONTENT_DETAIL_KEY + id;
        String cacheDetail = stringRedisTemplate.opsForValue().get(detailKey);
        try{
            if(cacheDetail != null){
                return Result.ok(objectMapper.readValue(cacheDetail, ContentVO.class));
            }

        } catch (JsonProcessingException e) {
            log.error("缓存内容解析失败", e);
        }
        Content content = query().eq("id", id).one();
        if (content == null || ContentConstant.ARCHIVED.equals(content.getStatus())) {
            throw new BusinessException("内容不存在");
        }
        // 阅读量+1
        content.setViews((content.getViews() == null ? 0 : content.getViews()) + 1);
        updateById(content);

        ContentVO vo = new ContentVO();
        BeanUtils.copyProperties(content, vo);
        // 填充点赞状态
        String likeSetKey = RedisKeyConstant.CONTENT_LIKE_KEY + id;
        Boolean isMember = stringRedisTemplate.opsForSet().isMember(likeSetKey, String.valueOf(userId));
        vo.setLiked(Boolean.TRUE.equals(isMember));
        try {
            int ttl=RedisTimeConstant.CONTENT_DETAIL_EXPIRE_TIME
                    +ThreadLocalRandom.current().nextInt(RedisTimeConstant.OFFSET_TIME);
            stringRedisTemplate.opsForValue().set(detailKey, objectMapper.writeValueAsString(vo)
                    , ttl, TimeUnit.SECONDS);
        } catch (JsonProcessingException e) {
            log.error("缓存内容写入失败", e);
        }

        return Result.ok(vo);
    }
}