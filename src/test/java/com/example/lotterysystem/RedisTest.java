package com.example.lotterysystem;

import com.example.lotterysystem.common.utils.RedisUtil;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@org.junit.jupiter.api.Disabled(
        "Legacy integration test; requires external infrastructure"
)
@SpringBootTest
public class RedisTest {

    private static final Logger log = LoggerFactory.getLogger(RedisTest.class);

    @Autowired
    private RedisUtil redisUtil;

    @Test
    public void redisKeyTest() throws Exception {
        log.info("开始进行Redis工具类RedisUtil的Key以及String类型数据操作相关方法的测试如下：");

        String key1 = "person1";
        boolean hasKey = redisUtil.hasKey(key1);
        log.info("检测redis中是否有Key[{}],检测结果为:{}.", key1, hasKey);

        if (hasKey) {
            String key1Value = redisUtil.get(key1);
            // 【修复】第16行：补充key1参数，匹配{}占位符
            log.info("Key[{}]的值为:{}", key1, key1Value);
        }

        String value1 = "zhenye1";
        redisUtil.set(key1, value1);
        hasKey = redisUtil.hasKey(key1);
        log.info("设置了Key[{}]的值为:{},此时再判断是否存在Key值结果为:{}", key1, value1, hasKey);

        Long toBeExpiredTime0 = redisUtil.getExpire(key1);
        log.info("不设置Key[{}]的过期时间，即表示永不过期---其过期时间默认值为{}", key1, toBeExpiredTime0);

        Long time1 = 10L;
        redisUtil.setExpire(key1, time1);
        log.info("设置了Key[{}]的过期时间为:{}", key1, time1);

        Long toBeExpiredTime1 = redisUtil.getExpire(key1);
        log.info("此时Key[{}]的剩余过期时间为:{}", key1, toBeExpiredTime1);

        Thread.sleep(5000L);
        Long toBeExpiredTime2 = redisUtil.getExpire(key1);
        log.info("此时Key[{}]的剩余过期时间为:{}", key1, toBeExpiredTime2);

        Thread.sleep(6000L);
        Long toBeExpiredTime3 = redisUtil.getExpire(key1);
        log.info("此时Key[{}]的剩余过期时间为:{},此时该键已经过期", key1, toBeExpiredTime3);

        String key2 = "person2";
        String value2 = "zhenye2";
        String key3 = "person3";
        String value3 = "zhenye3";

        redisUtil.set(key2, value2);
        redisUtil.set(key3, value3);
        log.info("设置Key2[{}]和Key3[{}]后，判断其是否存在:{}", key2, key3,
                (redisUtil.hasKey(key2) || redisUtil.hasKey(key3)));

        redisUtil.del(key2, key3);
        log.info("删除了Key2[{}]和Key3[{}]后,判断其是否存在:{}", key2, key3,
                (redisUtil.hasKey(key2) || redisUtil.hasKey(key3)));
    }
}