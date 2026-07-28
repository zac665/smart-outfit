package com.smartfitout.common.constant;

/**
 * Redis 缓存过期时间常量（秒）。
 * 当前各模块默认 TTL 相同，后续可按需独立调整。
 */
public class RedisTimeConstant {
    //用户信息过期时间:5分钟
    public static final int USER_INFO_EXPIRE_TIME = 5*60 ;
    //衣物列表过期时间:5分钟
    public static final int CLOTH_LIST_EXPIRE_TIME = 5*60 ;
    //内容列表信息过期:5分钟
    public static final int CONTENT_LIST_EXPIRE_TIME = 5*60 ;
    //标签列表过期时间:5分钟
    public static final int TAG_LIST_EXPIRE_TIME = 5*60 ;
    //内容点赞过期时间:5分钟
    public static final int CONTENT_LIKE_SET_EXPIRE_TIME = 5*60 ;
    //内容详情过期时间:5分钟
    public static final int CONTENT_DETAIL_EXPIRE_TIME = 5*60 ;
    //偏移时间:60秒
    public static final int OFFSET_TIME = 60 ;
    //AI对话RAG检索结果缓存:5分钟
    public static final int AI_RAG_CACHE_EXPIRE = 5*60 ;
    //AI对话响应缓存:10分钟
    public static final int AI_RESP_CACHE_EXPIRE = 10*60 ;
}
