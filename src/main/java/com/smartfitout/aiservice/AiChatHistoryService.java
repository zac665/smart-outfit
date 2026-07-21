package com.smartfitout.aiservice;

import com.smartfitout.pojo.entity.AiChatHistory;
import com.smartfitout.pojo.vo.ConversationVO;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
* @author 沈浩冬
* @description 针对表【ai_chat_history(AI对话历史表)】的数据库操作Service
* @createDate 2026-07-16 15:56:58
*/
public interface AiChatHistoryService extends IService<AiChatHistory> {

    /**
     * 获取用户的所有会话列表（按 conversationId 分组聚合）
     * @param userId 用户ID
     * @return 会话摘要列表，按最后活跃时间降序
     */
    List<ConversationVO> getConversationList(Long userId);

    /**
     * 删除指定会话的所有历史记录
     * @param conversationId 会话ID
     * @param userId 用户ID（安全校验，防止跨用户删除）
     * @return 是否删除成功
     */
    boolean deleteConversation(String conversationId, Long userId);
}
