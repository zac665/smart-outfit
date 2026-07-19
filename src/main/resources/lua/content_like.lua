local setKey = KEYS[1]
local countKey = KEYS[2]
local userId = ARGV[1]
local ttl = tonumber(ARGV[2])

-- 判断用户是否已经点赞
local isLiked = redis.call('SISMEMBER', setKey, userId);

if isLiked == 1 then
    redis.call('SREM', setKey, userId)
    redis.call('DECR', countKey)

    local num = redis.call('GET', countKey)
    if tonumber(num) < 0 then
        redis.call('SET', countKey, 0)
    end
    redis.call('EXPIRE', setKey, ttl)
    redis.call('EXPIRE', countKey, ttl)
    return 0 --取消点赞成功
else
    --未点赞，计数+1，添加用户
    redis.call('SADD', setKey, userId)
    redis.call('INCR', countKey)
    redis.call('EXPIRE', setKey, ttl)
    redis.call('EXPIRE', countKey, ttl)
    return 1 --点赞成功
end
