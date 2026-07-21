package com.smartfitout.common.constant;

public class RedisKeyConstant {
    // Refresh Token key:{userId}
    public static final String REFRESH_TOKEN_KEY = "fitout:user:refresh_token_key:";
    // AccessToken 黑名单 key:{accessToken}
    public static final String ACCESS_TOKEN_BLACKLIST = "fitout:user:access_token:blacklist:";
    //用户信息 key:{userId}
    public static final String USER_INFO_KEY = "fitout:user:info:";
    //衣物信息 key:{userId}
    public static final String CLOTHES_INFO_KEY = "fitout:clothes:info:";
    //广场内容信息 key
    public static final String CONTENT_INFO_KEY = "fitout:content:";
    //标签信息 key
    public static final String TAG_INFO_KEY = "fitout:tag:info:";
    //管理员内容信息 key
    public static final String ADMIN_CONTENT_INFO_KEY = "fitout:content:admin:";
    //内容点赞集合 key:{contentId}（独立命名空间，避免被evictContentCache误清）
    public static final String CONTENT_LIKE_KEY = "fitout:like:set";
    //内容点赞数 key:{contentId}
    public static final String CONTENT_LIKE_COUNT_KEY = "fitout:like:count";
    //内容详情 key:{contentId}
    public static final String CONTENT_DETAIL_KEY = "fitout:content:detail:ID";
    //AI对话：穿搭广场内容RAG检索结果缓存 key:{userId}:{keyword}
    public static final String AI_RAG_CONTEXT_KEY = "fitout:ai:rag:";
    //AI对话：通用问题响应缓存 key:{userId}:{normalizedMessage}
    public static final String AI_CHAT_RESPONSE_KEY = "fitout:ai:resp:";
    //AI对话：对话记忆持久化 key:{conversationId}
    public static final String AI_MEMORY_KEY = "fitout:ai:memory:";
    //AI对话：衣物向量索引持久化 key:{userId}
    public static final String CLOTHES_VECTOR_KEY = "fitout:ai:vector:clothes:";
}
