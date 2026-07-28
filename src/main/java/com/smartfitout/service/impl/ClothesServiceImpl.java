package com.smartfitout.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartfitout.common.constant.RedisKeyConstant;
import com.smartfitout.common.constant.RedisTimeConstant;
import com.smartfitout.common.result.Result;
import com.smartfitout.common.util.UserContext;
import com.smartfitout.exception.BusinessException;
import com.smartfitout.pojo.dto.ClothesDTO;
import com.smartfitout.pojo.dto.ClothesSaveDTO;
import com.smartfitout.pojo.dto.PageDTO;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.pojo.vo.ClothesVO;
import com.smartfitout.service.ClothesService;
import com.smartfitout.aiservice.ClothesRagService;
import com.smartfitout.mapper.ClothesMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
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

/**
 * @author 沈浩冬
 * @description 针对表【clothes(衣物表)】的数据库操作Service实现
 * @createDate 2026-07-16 15:56:58
 */
@Slf4j
@Service
public class ClothesServiceImpl extends ServiceImpl<ClothesMapper, Clothes>
        implements ClothesService {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    @Lazy
    private ClothesRagService clothesRagService;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${upload.clothes-dir:./uploads/clothes/}")
    private String clothesDir;

    @Value("${upload.clothes-url-prefix:/uploads/clothes/}")
    private String clothesUrlPrefix;

    /**
     * 清除当前用户的所有衣物列表缓存（包含所有分页）
     */
    private void evictCache(Long userId) {
        String pattern = RedisKeyConstant.CLOTHES_INFO_KEY + userId + ":*";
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
            log.warn("衣物缓存清除失败（忽略）: {}", e.getMessage());
        }
    }

    @Override
    public Result getClothesPage(ClothesDTO clothesDTO) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        //时间降序（字段名与数据库保持一致）
        Page<Clothes> page = clothesDTO.toMPPage(new OrderItem().setColumn("created_at").setAsc(false));

        // 缓存key包含所有查询条件，避免不同筛选条件共用缓存
        String clothesKey = RedisKeyConstant.CLOTHES_INFO_KEY
                + userId + ":"
                +clothesDTO.buildCacheSuffix();
        String cacheClothes = stringRedisTemplate.opsForValue().get(clothesKey);
        try {
            if (cacheClothes != null) {
                return Result.ok(objectMapper.readValue(cacheClothes, PageDTO.class));
            }
        } catch (JsonProcessingException e) {
            evictCache(userId);
            throw new BusinessException("缓存数据解析失败,已清除缓存");
        }
        query().eq("user_id", userId)
                .eq(StrUtil.isNotBlank(clothesDTO.getCategory()), "category", clothesDTO.getCategory())
                .eq(StrUtil.isNotBlank(clothesDTO.getSeason()), "season", clothesDTO.getSeason())
                .eq(StrUtil.isNotBlank(clothesDTO.getStatus()), "status", clothesDTO.getStatus())
                .like(StrUtil.isNotBlank(clothesDTO.getKeyword()), "name", clothesDTO.getKeyword())
                .page(page);
        PageDTO<ClothesVO> pageDTO = PageDTO.of(page, ClothesVO.class);

        // 不缓存空结果，避免首次查询为空后一直命中空缓存
        if (CollUtil.isEmpty(pageDTO.getList())) {
            return Result.ok(pageDTO);
        }

        try {
            int ttl = RedisTimeConstant.CLOTH_LIST_EXPIRE_TIME
                    + ThreadLocalRandom.current().nextInt(RedisTimeConstant.OFFSET_TIME);
            stringRedisTemplate.opsForValue().set(clothesKey,
                    objectMapper.writeValueAsString(pageDTO), ttl, TimeUnit.SECONDS);

        } catch (JsonProcessingException e) {
            throw new BusinessException("缓存数据写入失败");
        }

        return Result.ok(pageDTO);
    }

    @Override
    public Result addClothes(ClothesSaveDTO dto) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BusinessException("用户未登录");
        }
        if(StrUtil.isBlank(dto.getCategory())) {
            throw new BusinessException("类别不能为空");
        }
        if(StrUtil.isBlank(dto.getSeason())) {
            throw new BusinessException("季节不能为空");
        }
        if(StrUtil.isBlank(dto.getStatus())) {
            throw new BusinessException("状态不能为空");
        }
        Clothes clothes = new Clothes();
        clothes.setName(dto.getName());
        clothes.setCategory(dto.getCategory());
        clothes.setSeason(dto.getSeason());
        clothes.setStatus(dto.getStatus());
        clothes.setColor(dto.getColor());
        clothes.setMaterial(dto.getMaterial());
        clothes.setImage(dto.getImage());
        clothes.setUserId(userId);
        clothes.setCreatedAt(LocalDateTime.now());
        clothes.setUpdatedAt(LocalDateTime.now());
        save(clothes);
        evictCache(userId);

        // 同步向量索引（新增衣物）
        try {
            clothesRagService.indexSingleClothes(clothes);
        } catch (Exception e) {
            // 索引失败不影响主流程，下次查询时会自动重建
        }

        return Result.ok();
    }

    @Override
    public Result updateClothes(ClothesSaveDTO dto) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        if (dto.getId() == null) {
            return Result.fail("衣物ID不能为空");
        }
        // 确保只能修改自己的衣物
        Clothes existing = getById(dto.getId());
        if (existing == null || !existing.getUserId().equals(userId)) {
            return Result.fail("衣物不存在");
        }
        // 仅复制 DTO 中非空的可写字段，防止覆盖 userId/createdAt 等内部字段
        if (dto.getName() != null) {
            existing.setName(dto.getName());
        }
        if (dto.getCategory() != null) {
            existing.setCategory(dto.getCategory());
        }
        if (dto.getSeason() != null) {
            existing.setSeason(dto.getSeason());
        }
        if (dto.getStatus() != null) {
            existing.setStatus(dto.getStatus());
        }
        if (dto.getColor() != null) {
            existing.setColor(dto.getColor());
        }
        if (dto.getMaterial() != null) {
            existing.setMaterial(dto.getMaterial());
        }
        if (dto.getImage() != null) {
            existing.setImage(dto.getImage());
        }
        existing.setUpdatedAt(LocalDateTime.now());
        updateById(existing);
        evictCache(userId);

        // 同步向量索引（仅增量更新单件，避免全量重建导致更新变慢）
        try {
            clothesRagService.updateSingleClothesIndex(existing);
        } catch (Exception e) {
            // 索引更新失败不影响主流程
        }
        return Result.ok();
    }

    @Override
    public Result deleteClothes(Long id) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        Clothes existing = getById(id);
        if (existing == null || !existing.getUserId().equals(userId)) {
            return Result.fail("衣物不存在");
        }
        deleteClothesImage(existing.getImage());
        removeById(id);
        evictCache(userId);

        // 同步向量索引（删除衣物）
        try {
            clothesRagService.removeClothesIndex(id, userId);
        } catch (Exception e) {
            // 索引删除失败不影响主流程
        }
        return Result.ok();
    }

    @Override
    public Result batchDeleteClothes(List<Long> ids) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Result.fail("用户未登录");
        }
        if (CollUtil.isEmpty(ids)) {
            return Result.fail("请选择要删除的衣物");
        }
        // 查询要删除的衣物，删除对应图片
        List<Clothes> clothesList = query().in("id", ids).eq("user_id", userId).list();
        for (Clothes clothes : clothesList) {
            deleteClothesImage(clothes.getImage());
        }
        // 只删除自己的衣物
        remove(query().in("id", ids).eq("user_id", userId).getWrapper());
        evictCache(userId);

        // 同步向量索引（批量删除后重建）
        try {
            clothesRagService.reindexUserClothes(userId);
        } catch (Exception e) {
            // 索引重建失败不影响主流程
        }
        return Result.ok();
    }

    /**
     * 删除衣物图片文件
     */
    private void deleteClothesImage(String imageUrl) {
        if (imageUrl != null && imageUrl.startsWith(clothesUrlPrefix)) {
            String filename = imageUrl.substring(clothesUrlPrefix.length());
            File file = new File(clothesDir, filename);
            if (file.exists()) {
                file.delete();
            }
        }
    }

    @Override
    public Result uploadClothesImage(MultipartFile file) {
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
        String ext = "";
        if (originalFilename != null && originalFilename.contains(".")) {
            ext = originalFilename.substring(originalFilename.lastIndexOf("."));
        }
        String newFilename = userId + "_" + UUID.randomUUID().toString().substring(0, 8) + ext;
        File dir = new File(clothesDir);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        File dest = new File(dir, newFilename);
        try {
            file.transferTo(dest.toPath());
        } catch (IOException e) {
            throw new BusinessException("图片保存失败");
        }
        String imageUrl = clothesUrlPrefix + newFilename;

        return Result.ok(Map.of("url", imageUrl));
    }
}