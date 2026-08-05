package com.example.lotterysystem.common.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/**
 * @author: yibo
 */
@Component
public class RedisUtil {

    private static final Logger logger = LoggerFactory.getLogger(RedisUtil.class);

    /**
     * 仅当缓存值与期望值相同时才删除。
     * 比较和删除在 Redis Lua 脚本中原子完成。
     */
    private static final DefaultRedisScript<Long>
            COMPARE_AND_DELETE_SCRIPT =
            new DefaultRedisScript<>(
                    "if redis.call('get', KEYS[1]) == ARGV[1] " +
                            "then return redis.call('del', KEYS[1]) " +
                            "else return 0 end",
                    Long.class
            );


    /**
     * RedisTemplate :  先将被存储的数据转换成 字节数组（不可读），再存储到redis中，读取的时候按照字节数组读取
     * StringRedisTemplate ： 直接存放的就是 string (可读)
     * 项目背景：String,String
     */
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    // --------------- String ----------------------

    /**
     * 设置值
     *
     * @param key
     * @param value
     * @return
     */
    public boolean set(String key, String value) {
        try {
            stringRedisTemplate.opsForValue().set(key, value);
            return true;
        } catch (Exception e) {
            logger.error("Redis操作失败，key={}", key, e);
            return false;
        }
    }

    /**
     * 设置值（设置过期时间）
     *
     * @param key
     * @param value
     * @param time   单位：秒
     * @return
     */
    public boolean set(String key, String value, Long time) {
        try {
            stringRedisTemplate.opsForValue().set(key, value, time, TimeUnit.SECONDS);
            return true;
        } catch (Exception e) {
            logger.error("Redis操作失败，key={}", key, e);
            return false;
        }
    }

    /**
     * 获取值
     *
     * @param key
     * @return
     */
    public String get(String key) {
        try {
            return StringUtils.hasText(key)
                    ? stringRedisTemplate.opsForValue().get(key)
                    : null;
        } catch (Exception e) {
            logger.error("RedisUtil error, get({})", key, e);
            return null;
        }
    }

    /**
     * 删除值
     *
     * @param key
     * @return
     */
    public boolean del(String... key) {
        try {
            if (null != key && key.length > 0) {
                if (key.length == 1) {
                    stringRedisTemplate.delete(key[0]);
                } else {
                    stringRedisTemplate.delete(
                            (Collection<String>)CollectionUtils.arrayToList(key)
                    );
                }
            }
            return true;
        } catch (Exception e) {
            logger.error("RedisUtil error, del({})", key, e);
            return false;
        }
    }

    /**
     * 判断key是否存在
     *
     * @param key
     * @return
     */
    /**
     * 原子校验缓存值并删除。
     *
     * @param key           Redis key
     * @param expectedValue 期望值
     * @return 值匹配且成功删除时返回 true
     */
    public boolean compareAndDelete(
            String key,
            String expectedValue) {

        if (!StringUtils.hasText(key)
                || !StringUtils.hasText(expectedValue)) {
            return false;
        }

        try {
            Long result = stringRedisTemplate.execute(
                    COMPARE_AND_DELETE_SCRIPT,
                    Collections.singletonList(key),
                    expectedValue
            );

            return Long.valueOf(1L).equals(result);
        } catch (Exception e) {
            logger.error(
                    "RedisUtil error, compareAndDelete({})",
                    key,
                    e
            );
            return false;
        }
    }

    public boolean hasKey(String key) {
        try {
            return StringUtils.hasText(key)
                    ? stringRedisTemplate.hasKey(key)
                    : false;
        } catch (Exception e) {
            logger.error("RedisUtil error, hasKey({})", key, e);
            return false;
        }

    }
    // 在 RedisUtil 类中添加以下方法：

    /**
     * 设置过期时间
     * @param key 键
     * @param time 时间（秒）
     * @return true成功 false失败
     */
    public boolean setExpire(String key, long time) {
        try {
            if (time > 0) {
                stringRedisTemplate.expire(key, time, TimeUnit.SECONDS);
            }
            return true;
        } catch (Exception e) {
            logger.error("RedisUtil error, setExpire({}, {})", key, time, e);
            return false;
        }
    }

    /**
     * 获取过期时间
     * @param key 键
     * @return 剩余时间（秒），返回-1表示永不过期，-2表示不存在
     */
    public long getExpire(String key) {
        try {
            return stringRedisTemplate.getExpire(key, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.error("RedisUtil error, getExpire({})", key, e);
            return -2; // 出错返回-2（表示不存在）
        }
    }


    /**
     * 原子写入，仅当 key 不存在时成功。
     * 用于业务幂等控制。
     *
     * @param key key
     * @param value value
     * @param time 过期时间，单位秒
     * @return true：获得处理权；false：key 已存在
     */
    public boolean setIfAbsent(
            String key,
            String value,
            long time) {

        if (!StringUtils.hasText(key)
                || !StringUtils.hasText(value)
                || time <= 0) {
            throw new IllegalArgumentException(
                    "Redis SET NX 参数无效"
            );
        }

        try {
            Boolean success =
                    stringRedisTemplate
                            .opsForValue()
                            .setIfAbsent(
                                    key,
                                    value,
                                    time,
                                    TimeUnit.SECONDS
                            );

            return Boolean.TRUE.equals(success);

        } catch (Exception e) {
            logger.error(
                    "RedisUtil error, setIfAbsent({}, {} seconds)",
                    key,
                    time,
                    e
            );

            /*
             * 幂等服务异常时不能返回 false。
             * false 会被误认为重复消息并直接确认，造成消息丢失。
             * 抛出异常才能触发 RabbitMQ 重试。
             */
            throw new IllegalStateException(
                    "Redis SET NX 执行失败",
                    e
            );
        }
    }
}
/**
 * 1. 核心功能拆解

        它封装了针对 Redis 中 String（字符串） 数据类型的最基础、最常用的操作：

        写数据：

        set(key, value)：普通的键值对存储。

        set(key, value, time)：存储键值对的同时，直接设置过期时间（如：验证码、缓存数据）。

        读数据：

        get(key)：根据键获取对应的值。

        删数据：

        del(String... key)：支持删除单个键，也支持通过可变参数一次性删除多个键（批量删除）。

        键值状态管理：

        hasKey(key)：判断某个键是否存在。

        setExpire(key, time)：为已存在的键单独设置或重置过期时间。

        getExpire(key)：查询某个键还有多久过期（用于续期逻辑或状态检查
 */