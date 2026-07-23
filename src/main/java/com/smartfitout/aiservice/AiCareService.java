package com.smartfitout.aiservice;

import com.smartfitout.common.result.Result;

/**
 * AI 衣物保养建议服务接口
 */
public interface AiCareService {

    /**
     * 查询衣物已有的 AI 保养建议
     * @param clothesId 衣物ID
     * @param userId 用户ID
     * @return 包含 hasAdvice 和 advice 的结果
     */
    Result getCareAdvice(Long clothesId, Long userId);

    /**
     * 落库保存 AI 保养建议（幂等覆盖）
     * @param clothesId 衣物ID
     * @param content 保养建议内容
     * @param userId 用户ID
     * @return 操作结果
     */
    Result saveCareAdvice(Long clothesId, String content, Long userId);
}
