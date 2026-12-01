package com.qidiangk.xfhj.gateway.gateway.config;

import com.qidiangk.xfhj.platform.redis.handler.RedisPrefixHandler;

/**
 * jpower-core-redis 3.0.7-xfhj-boot4 只提供了 {@code RedisPrefixHandler} 接口，
 * 没有给出任何默认实现（jar 内唯一的 PrefixRedissonHandler 是 NameMapper 的包装，
 * 构造时反过来要求注入 RedisPrefixHandler）。Boot 4 版本把这层依赖做成了硬依赖，
 * 缺 bean 时 RedisConfig 里的 RedisTemplate 无法创建，最终报
 * "No qualifying bean of type RedisTemplate&lt;String, Object&gt;"。
 *
 * <p>这里补一个不启用前缀的默认实现：getPrefix 返回空串，配合
 * {@code jpower.redis.prefix.enabled=false}，Redis key 保持原样，
 * 与项目此前的行为一致。后续若要做多租户 key 隔离，改这里的 getPrefix 即可。
 */
public class XfhjRedisPrefixHandler implements RedisPrefixHandler {

    @Override
    public String getPrefix(String key) {
        return "";
    }

    @Override
    public boolean deleteForAll(String key) {
        return true;
    }
}
