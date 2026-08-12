# Lottery System

## 项目介绍

一个基于 Spring Boot 的企业级抽奖系统后端，支持活动管理、奖品发放、用户抽奖、中奖记录查询等核心业务。涵盖认证鉴权、Redis 原子操作、RabbitMQ 异步消息处理、数据加密存储等工程实践。

## 项目亮点

- **JWT 认证与角色授权**：基于 JWT 完成登录认证，通过管理员角色拦截实现接口授权，完成 13 个核心业务接口的权限边界审计
- **Redis Lua 原子验证码**：通过 `compare + delete` 原子操作防止验证码重复消费，100 并发 × 20 轮、累计 2,000 次竞争验证，重复消费、失败轮次及执行异常均为 0
- **Cache-Aside 缓存策略**：中奖记录采用 Cache-Aside 热缓存，降低热点查询回源数据库压力；100 并发四轮端到端压测平均吞吐约 209 req/s
- **RabbitMQ 异步抽奖**：可靠消息投递 + 死信队列 + Redis SET NX 幂等消费
- **数据安全**：手机号等敏感字段通过 Hutool `SecureUtil.aes()` 加密存储
- **状态流转管理**：对活动、奖品和用户相关状态进行转换控制，并在异常场景下执行状态回滚与业务补偿

## 系统架构

```
┌──────────────┐     ┌──────────────┐     ┌──────────────┐
│   Client     │────▶│  Controller  │────▶│   Service    │
└──────────────┘     └──────┬───────┘     └──────┬───────┘
                             │                    │
                     ┌───────┴───────┐     ┌───────┴───────┐
                     │  Interceptor  │     │   Redis/MQ    │
                     │  JWT + Admin  │     │  缓存/消息     │
                     └───────────────┘     └──────┬───────┘
                                                    │
                                           ┌────────┴────────┐
                                           │    Mapper/DAO   │
                                           │  MyBatis + AES  │
                                           └────────┬────────┘
                                                    │
                                           ┌────────┴────────┐
                                           │   MySQL 8.0     │
                                           └─────────────────┘
```

> TODO：后续替换为正式架构图。

## 技术栈

| 类别 | 技术 | 版本 |
|------|------|------|
| 语言 | Java | 17 |
| 框架 | Spring Boot | 3.2.6 |
| ORM | MyBatis | 3.0.3 |
| 数据库 | MySQL | 8.0 |
| 缓存 | Redis (Lettuce) | — |
| 消息队列 | RabbitMQ | — |
| 认证 | JWT (jjwt) | 0.11.5 |
| 工具库 | Hutool | 5.8.25 |
| 测试 | JUnit 5 + Mockito | — |
| 性能测试 | Apache JMeter | 5.5 |

## 核心业务

### 活动管理

创建活动时关联奖品列表和参与人员列表，支持奖品等奖配置、状态（INIT → RUNNING → COMPLETED）按业务流程流转。活动详情查询采用 Cache-Aside 模式，优先读 Redis。

### 抽奖流程

```
管理员发起抽奖 → 发送 RabbitMQ 消息
    → MQ 消费者接收 → Redis SET NX 幂等校验
    → 状态转换 → 写入中奖记录 → 异步邮件通知
```

消息消费失败后进入死信处理链路，失败消息可持久化至 failed_message 表，并支持后续手动重试或补偿处理。

### 中奖记录查询

```
POST /winning-records/show
Body: {"activityId": <ACTUAL_ID>}
```

优先命中 Redis 热缓存（Cache Hit），缓存未命中时回源 MySQL 查询并回填 Redis（Cache Miss）。

## 认证与权限治理

- **JWT 登录认证**：`LoginInterceptor` 解析 `user_token` 请求头，将用户 ID 和身份写入 request attribute
- **管理员角色拦截**：`AdminInterceptor` 基于已认证身份判断 ADMIN 权限，不额外查库
- **权限审计**：对 13 个核心业务接口完成权限审计，39 个权限回归测试通过
- **匿名访问白名单**：`/message/login`、`/password/login`、`/register`、`/verification-code/send`、`/winning-records/show` 等接口无需认证

## Redis Lua 验证码原子消费

验证码校验采用 Redis Lua 脚本实现原子 compare-and-delete：

```lua
if redis.call('get', KEYS[1]) == ARGV[1]
then return redis.call('del', KEYS[1])
else return 0 end
```

**并发验证结果**（100 并发 × 20 轮，共 2000 次竞争）：

| 指标 | 结果 |
|------|------|
| 成功消费 | 20 次（每轮 1 次正确验证码） |
| 重复消费拒绝 | 1980 次 |
| duplicate consumption | 0 |
| failed rounds | 0 |
| execution exceptions | 0 |

## Redis 中奖记录缓存

中奖记录查询使用 Cache-Aside 策略：

- **Cache Hit**：命中 Redis key `WINNING_RECORDS_<activityId>` 后直接返回缓存的中奖记录；本次 Benchmark 目标活动包含 1000 条记录
- **Cache Miss**：缓存不存在时查询 MySQL（`idx_activity_id` 索引），将结果序列化回填 Redis
- **TTL**：约 172,800 秒（2 天），验证时 TTL 自然递减、未刷新

> Cache Hit 功能链路验证依据为 Redis key 存在、TTL 未刷新、STRLEN 不变及代码路径判断；未使用 Redis MONITOR 或数据库 query count / general log 进行独立动态追踪。

## JMeter Benchmark

### 测试配置

- **接口**：`POST /winning-records/show`
- **并发数**：100 / 125 / 150 / 200
- **时长**：60 秒
- **测试模式**：非 GUI 模式，Loop Forever + Scheduler

### 100 并发四轮结果

| 指标 | Run1 | Run2 | Run3 | Run4 | 平均 |
|------|------|------|------|------|------|
| Requests | 12,215 | 12,766 | 13,229 | 12,087 | — |
| Throughput (req/s) | 202.81 | 211.90 | 219.57 | 200.42 | **208.68** |
| Avg (ms) | 451.96 | 432.75 | 417.41 | 457.27 | **439.85** |
| P95 (ms) | 699 | 599 | 550.5 | 636 | **621.1** |
| P99 (ms) | 841 | 649 | 657 | 748 | **723.8** |
| Errors | 0 | 0 | 0 | 0 | — |

**累计**：50,297 requests，0 errors，错误率 0%。

> 表中的 P95/P99 平均值为四轮结果的简单均值，仅用于观察轮次稳定性，并非将 50,297 个请求合并后重新计算得到的总体 percentile。

### 阶梯压测结果

| 指标 | 100t | 125t | 150t | 200t |
|------|------|------|------|------|
| Throughput (req/s) | 208.68 | 204.01 | 186.82 | 182.83 |
| Avg (ms) | 439.85 | 550.86 | 701.18 | 910.81 |
| P95 (ms) | 621 | 732 | 1041 | 1701 |
| P99 (ms) | 724 | 772 | 1165 | 2318 |
| Errors | 0 | 0 | 0 | 0 |

### 容量结论

当前本地单机测试环境中（Spring Boot + Redis 热缓存 + JSON 序列化 + HTTP 返回 1000 条记录）：

- 100 并发附近表现出较高吞吐效率
- 125 并发开始出现边际收益下降
- 150 并发以后出现明显性能退化和请求排队现象

> 以上为本地单机环境端到端测试结果，不等同于 Redis 本身 QPS 或生产环境承载能力。

## RabbitMQ 异步与幂等

### 可靠消息投递

`ReliableRabbitPublisher` 使用 Publisher Confirm + Mandatory 机制确认 Broker 接收状态，并识别不可路由消息。

### 幂等消费

MQ 消费者通过 Redis SET NX 实现抽奖消息的幂等处理：

```java
String idempotencyKey = "LOTTERY_DRAW_" + activityId + "_" + prizeId;
boolean acquired = redisUtil.setIfAbsent(idempotencyKey, messageId, timeout);
if (!acquired) {
    return; // 重复消息，忽略
}
```

### 死信处理

`DlxReceiver` 监听死信队列，失败消息持久化到 `failed_message` 表，支持后续手动重试。

## 数据安全

### 敏感字段加密

`EncryptTypeHandler` 基于 MyBatis TypeHandler 机制，对 `winner_phone_number` 等敏感字段进行透明加解密：

- **写入**：`SecureUtil.aes(keyBytes).encryptHex(phone)`
- **读取**：`aes.decryptStr(ciphertext)`

加密密钥通过环境变量注入，不硬编码在源码中。

### 全局异常处理

`GlobalExceptionHandler` 统一处理 ControllerException / ServiceException / 未知异常，返回标准化错误响应。

## 测试体系

| 测试类型 | 覆盖内容 |
|----------|----------|
| 单元测试 | Service 层业务逻辑、工具类 |
| 集成测试 | Redis 操作、JWT 解析 |
| 权限测试 | 39 个权限回归测试覆盖 13 个核心接口 |
| Benchmark | Redis 热缓存性能阶梯测试（100~200 并发） |

## 项目结构

```
lottery-system/
├── src/main/java/com/example/lotterysystem/
│   ├── common/          # 通用组件
│   │   ├── config/          # Spring 配置（拦截器、RabbitMQ、线程池）
│   │   ├── converter/       # HTTP 消息转换器
│   │   ├── errorcode/       # 错误码定义
│   │   ├── exception/       # 自定义异常
│   │   ├── interceptor/     # LoginInterceptor / AdminInterceptor
│   │   ├── pojo/            # CommonResult 通用响应
│   │   └── utils/           # RedisUtil / JWTUtil / MailUtil / CaptchaUtil
│   ├── controller/      # Web 控制层
│   │   ├── param/           # 请求参数 DTO
│   │   ├── result/          # 响应 DTO
│   │   └── handler/         # GlobalExceptionHandler
│   ├── dao/             # 数据访问层
│   │   ├── dataobject/      # 数据库实体
│   │   ├── handler/         # EncryptTypeHandler
│   │   └── mapper/          # MyBatis Mapper
│   └── service/         # 业务逻辑层
│       ├── impl/            # Service 实现
│       ├── mq/              # RabbitMQ 消费者 / 发布者 / 死信处理
│       ├── dto/             # 数据传输对象
│       ├── enums/           # 枚举常量
│       └── activitystatus/ # 活动状态流转管理
├── benchmark/           # 性能测试与基准数据
│   ├── README.md
│   ├── jmeter/              # JMeter 测试计划
│   ├── sql/                 # Benchmark SQL（cleanup/verify）
│   └── tools/               # 数据生成工具
└── pom.xml
```

## 快速开始

### 环境要求

- JDK 17
- MySQL 8.x
- Redis
- RabbitMQ
- Maven

### 启动步骤

1. **配置环境变量**（敏感配置仅列名称）

   ```
   DATA_AES_KEY               # AES 加密密钥（EncryptTypeHandler 使用）
   JWT_SECRET                 # JWT 签名密钥（JWTUtil 使用）
   SPRING_DATASOURCE_PASSWORD # MySQL 数据库密码
   SPRING_RABBITMQ_PASSWORD   # RabbitMQ 密码
   MAIL_PASSWORD              # 邮件服务授权码
   ```

2. **启动基础设施**

   ```bash
   # 确保 MySQL、Redis、RabbitMQ 正常运行
   ```

3. **启动应用**

   ```bash
   # Windows
   .\mvnw.cmd spring-boot:run

   # 或通过 IDEA 运行 LotterySystemApplication
   ```

4. **接口验证**

   ```
   POST http://127.0.0.1:8080/winning-records/show
   Body: {"activityId": <ACTUAL_ID>}
   ```

## Benchmark 链接

详细的 Benchmark 数据设计、JMeter 配置、压测结果与复现步骤请参考 [benchmark/README.md](benchmark/README.md)。

## 后续优化方向

- [ ] 引入 Redis Cluster 提升缓存层可用性
- [ ] 实现分布式限流（Sentinel / Token Bucket）
- [ ] 接入链路追踪（SkyWalking / Zipkin）
- [ ] 补充 Cache Miss 路径的 Benchmark 数据
- [ ] 迁移短信验证码为可插拔实现
- [ ] 引入 Docker Compose 实现一键本地环境搭建