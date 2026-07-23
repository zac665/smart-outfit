package com.smartfitout.aiservice.impl;

import com.smartfitout.aiservice.AiCareService;
import com.smartfitout.common.result.Result;
import com.smartfitout.pojo.entity.Clothes;
import com.smartfitout.service.ClothesService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * AI 衣物保养建议服务实现
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiCareServiceImpl implements AiCareService {

    private final ClothesService clothesService;

    @Override
    public Result getCareAdvice(Long clothesId, Long userId) {
        Clothes clothes = clothesService.getById(clothesId);
        if (clothes == null || !userId.equals(clothes.getUserId())) {
            return Result.fail("衣物不存在或无权访问");
        }
        String advice = clothes.getCareAdvice();
        boolean hasAdvice = advice != null && !advice.isBlank();
        Map<String, Object> data = new HashMap<>(2);
        data.put("hasAdvice", hasAdvice);
        data.put("advice", hasAdvice ? advice : "");
        return Result.ok(data);
    }

    @Override
    public Result saveCareAdvice(Long clothesId, String content, Long userId) {
        Clothes clothes = clothesService.getById(clothesId);
        if (clothes == null || !userId.equals(clothes.getUserId())) {
            return Result.fail("衣物不存在或无权访问");
        }
        clothes.setCareAdvice(content);
        clothesService.updateById(clothes);
        return Result.ok();
    }
}
