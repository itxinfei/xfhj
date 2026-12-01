package com.qidiangk.xfhj.gateway.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import com.qidiangk.xfhj.platform.redis.handler.JpowerRedisTemplate;
import com.qidiangk.xfhj.platform.redis.handler.RedisPrefixHandler;
import com.qidiangk.xfhj.platform.redis.properties.RedisProperties;
import com.qidiangk.xfhj.platform.redis.serializer.CodecRedisSerializer;

/**
 * Spring Boot 4 将 Redis 自动配置拆到 spring-boot-data-redis 后，jpower-core-redis
 * 里 RedisConfig 声明的 RedisTemplate 无法满足 RedisService 的注入（启动报
 * "No qualifying bean of type RedisTemplate&lt;String, Object&gt;"）。
 *
 * <p>这里用 @Primary 显式提供一个类型明确的 RedisTemplate，序列化复用 jpower 的
 * CodecRedisSerializer，保证键前缀与编码规则和框架其余部分一致。
 */
@Configuration
public class RedisTemplateConfig {

    /**
     * jpower 的 RedisProperties.Prefix 默认 enabled=true，一旦为 true，key 会被拼成
     * "prefix:key"；项目历史上并没有启用 key 前缀，直接沿用会让存量 key 全部读不到。
     * 这里在装配阶段显式关闭，避免依赖配置文件（配置项散落在 Nacos，容易漏配）。
     */
    public RedisTemplateConfig(RedisProperties redisProperties) {
        redisProperties.getPrefix().setEnabled(Boolean.FALSE);
    }

    /**
     * jpower-core-redis 只定义了 RedisPrefixHandler 接口、未提供默认实现，
     * 补一个不启用前缀的实现。
     */
    @Bean
    public RedisPrefixHandler redisPrefixHandler() {
        return new XfhjRedisPrefixHandler();
    }

    @Bean
    @Primary
    public RedisTemplate<String, Object> xfhjRedisTemplate(RedisConnectionFactory connectionFactory,
                                                           CodecRedisSerializer codecRedisSerializer,
                                                           RedisProperties redisProperties,
                                                           RedisPrefixHandler redisPrefixHandler) {
        JpowerRedisTemplate template = new JpowerRedisTemplate(connectionFactory, redisProperties, redisPrefixHandler);
        template.setKeySerializer(codecRedisSerializer.getKeyRedisSerializer());
        template.setHashKeySerializer(codecRedisSerializer.getKeyRedisSerializer());
        template.setValueSerializer(codecRedisSerializer.getValueRedisSerializer());
        template.setHashValueSerializer(codecRedisSerializer.getValueRedisSerializer());
        template.afterPropertiesSet();
        return template;
    }
}
