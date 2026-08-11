# Lottery System — Redis Warm Cache Benchmark

## 一、Benchmark 测试目标

本 benchmark 用于评估 Spring Boot 应用在 **Redis 热缓存命中** 场景下的端到端接口性能。

测试接口：

```
POST /winning-records/show
Content-Type: application/json

{"activityId":<ACTUAL_ID>}
```

**activityId 说明**：benchmark activity 使用 AUTO_INCREMENT，每次 cleanup/reseed 后 id 会变化。禁止硬编码固定值（如 74）。必须先查询获取真实 id：

```sql
SELECT id FROM activity
WHERE activity_name = '__BENCHMARK_REDIS_WINNING_RECORDS__';
```

将返回值记为 `<ACTUAL_ID>`，后续所有 Redis key、Jmeter 参数均使用此值。

Redis 缓存 key 格式：`WINNING_RECORDS_<ACTUAL_ID>`

测试对象不是「Redis 本身 QPS」，而是：**Spring Boot + Redis 热缓存读取 + JSON 反序列化/序列化 + HTTP 返回 1000 条中奖记录** 的端到端接口性能。

---

## 二、Benchmark 数据集

### 数据规模

| 类型 | activity 数 | 每 activity 记录数 | 小计 |
|------|------------|-------------------|------|
| target | 1 | 1000 | 1,000 |
| filler | 9 | 1000 | 9,000 |
| **合计** | **10** | — | **10,000** |

### 数据 marker

| Marker | 用途 |
|--------|------|
| `__BENCHMARK_REDIS_WINNING_RECORDS__` | target activity |
| `__BENCHMARK_REDIS_PRIZE__` | benchmark prize |
| `__BENCHMARK_REDIS_FILLER_01__` ~ `__BENCHMARK_REDIS_FILLER_09__` | 9 个 filler activity |

### 最终验证结果

| 验证项 | 结果 |
|--------|------|
| benchmark_record_count_by_name | 10000 |
| benchmark_record_count_by_join | 10000 |
| target_record_count_by_name | 1000 |
| target_record_count_by_join | 1000 |
| filler_record_count_by_name | 9000 |
| filler_record_count_by_join | 9000 |
| filler_activity_count | 9 |
| 每个 filler activity 记录数 | 各 1000 |
| activity_name / activity_id 一致性检查 | Empty set（无错配） |

### 索引验证

`EXPLAIN SELECT * FROM winning_record WHERE activity_id = ?`：

| 字段 | 值 |
|------|-----|
| type | ref |
| key | idx_activity_id |
| rows | ≈ 1000 |

**设计意图**：模拟「总表存在 10,000 条记录，但热点 activity 查询返回 1,000 条」的真实场景。

---

## 三、手机号加密 benchmark 数据

### 问题背景

最初 benchmark SQL 直接写入 11 位明文 synthetic phone number，逻辑为：

```
10000000000 + n   (target)
20000000000 + n   (filler)
```

但生产 `EncryptTypeHandler` 对 `winner_phone_number` 的约定为：

- **写入**：`SecureUtil.aes(keyBytes).encryptHex(plaintext)`
- **读取**：`aes.decryptStr(ciphertext)`

因此明文 benchmark 数据查询时触发：

```
IllegalBlockSizeException: last block incomplete in decryption
```

导致业务响应 `code=500, data=null`，Redis 无法回填。

### 解决方案

创建 `benchmark/tools/BenchmarkSqlGenerator.java`，使用当前已有 `DATA_AES_KEY`，严格复用生产加密方式：

```java
SecureUtil.aes(keyBytes).encryptHex(phone)
```

生成 `benchmark/generated/seed-winning-records.generated.sql`。

### 最终静态验证

| 检查项 | 结果 |
|--------|------|
| ciphertext 总数 | 10,000 |
| 长度 | 全部 32 字符 |
| 合法 Hex (`^[0-9A-Fa-f]+$`) | 10,000 / 10,000 |
| 明文 benchmark 手机号 | 0 |

> 注意：`DATA_AES_KEY` 不在任何文件、日志中出现。加密密钥通过运行时环境变量传入。

---

## 四、SQL 数据准备流程

### 1. Cleanup

```sql
-- 使用相对路径时，根据 MySQL CLI 当前工作目录调整
SOURCE benchmark/sql/cleanup-winning-records.sql;
```

### 2. Reseed（加密 SQL）

```sql
-- 使用加密后的 seed SQL
SOURCE benchmark/generated/seed-winning-records.generated.sql;
```

> **首次使用前必须先生成**：`benchmark/generated/seed-winning-records.generated.sql` 由 `benchmark/tools/BenchmarkSqlGenerator.java` 生成，不随 Git 提交（见 .gitignore）。clone 仓库后需先运行生成工具。
>
> **历史背景**：早期 benchmark 曾直接写入明文 synthetic phone number（如 `10000000000 + n`），导致 `EncryptTypeHandler` 解密异常；当前统一通过 `BenchmarkSqlGenerator` 生成符合生产加密格式的数据，工具从 `DATA_AES_KEY` 环境变量或 JVM Property 读取既有密钥。

### 3. Verify

```sql
SOURCE benchmark/sql/verify-winning-records.sql;
```

### 4. 查询实际 activityId

```sql
SELECT id FROM activity
WHERE activity_name = '__BENCHMARK_REDIS_WINNING_RECORDS__';
```

---

## 五、Cache Miss 验证

本轮实际验证数据（activityId = 74）：

**请求前**：

| Redis key | EXISTS | STRLEN |
|-----------|--------|--------|
| WINNING_RECORDS_74 | 0 | — |

发送请求：

```
POST /winning-records/show  {"activityId":74}
```

| 响应字段 | 值 |
|----------|-----|
| HTTP status | 200 |
| BusinessCode | 200 |
| DataCount | 1000 |

**请求后**：

| Redis key | EXISTS | TTL (秒) | STRLEN |
|-----------|--------|----------|--------|
| WINNING_RECORDS_74 | 1 | 172789 | 393001 |

TTL 设计值为约 172,800 秒（2 天），172,789 为验证瞬间的剩余值。

**确认链路**：Redis Miss → MySQL 查询 → 业务返回 1000 条 → Redis 回填。Cache Miss 链路验证通过。

---

## 六、Cache Hit 验证

**请求前**：

| Redis key | EXISTS | TTL (秒) | STRLEN |
|-----------|--------|----------|--------|
| WINNING_RECORDS_74 | 1 | 172789 | 393001 |

发送相同请求：

```
POST /winning-records/show  {"activityId":74}
```

| 响应字段 | 值 |
|----------|-----|
| HTTP status | 200 |
| BusinessCode | 200 |
| DataCount | 1000 |

**请求后**：

| Redis key | EXISTS | TTL (秒) | STRLEN |
|-----------|--------|----------|--------|
| WINNING_RECORDS_74 | 1 | 172724 | 393001 |

TTL 仅自然递减（172789 → 172724），未刷新至约 172,800；STRLEN 未变化。Cache Hit 功能链路验证通过。

> **注意**：本轮 Cache Hit 验证依据为 Redis key 存在、TTL 未刷新、STRLEN 不变及代码路径判断；未使用 Redis MONITOR 或数据库 query count / general log 进行独立动态追踪。因此可以确认 Cache Hit 功能链路符合预期，但不能将这些证据夸大为「独立运行时证明数据库绝对没有执行任何查询」。

---

## 七、JMeter 测试配置

### JMeter 版本

Apache JMeter 5.5

本机路径：`G:\apache-jmeter-5.5\apache-jmeter-5.5\bin\jmeter.bat`

### JMX 文件

`benchmark/jmeter/winning-records-warm-cache.jmx`

### 参数化配置

| 参数 | JMeter Property | 默认值 |
|------|----------------|--------|
| Threads | `${__P(threads,100)}` | 100 |
| Ramp-Up (秒) | `${__P(rampup,10)}` | 10 |
| Duration (秒) | `${__P(duration,60)}` | 60 |
| activityId | `${__P(activityId,74)}` | 74 |

### 接口配置

| 字段 | 值 |
|------|-----|
| Method | POST |
| Protocol | http |
| Host | 127.0.0.1 |
| Port | 8080 |
| Path | /winning-records/show |
| Header | `Content-Type: application/json` |
| Body | `{"activityId":${__P(activityId,74)}}` |

### Assertion

- 类型：Response Assertion
- 校验字段：response_data
- 匹配模式：Contains
- 目标文本：`"code":200`

### 运行模式

- 非 GUI 模式（`-n`）
- Loop Forever，由 Scheduler Duration 控制
- 无 View Results Tree / View Results in Table
- 不记录逐条响应详情

---

## 八、100 并发四轮结果

| 指标 | Run1 | Run2 | Run3 | Run4 | 四轮平均 |
|------|------|------|------|------|----------|
| Requests | 12,215 | 12,766 | 13,229 | 12,087 | — |
| Errors | 0 | 0 | 0 | 0 | — |
| Throughput (req/s) | 202.81 | 211.90 | 219.57 | 200.42 | **208.68** |
| Avg (ms) | 451.96 | 432.75 | 417.41 | 457.27 | **439.85** |
| P50 (ms) | 442 | 443 | 430 | 465 | **445** |
| P90 (ms) | 608.4 | 555 | 522 | 589 | **568.6** |
| P95 (ms) | 699 | 599 | 550.5 | 636 | **621.1** |
| P99 (ms) | 841 | 649 | 657 | 748 | **723.8** |

**100 并发累计**：Requests = 50,297，Errors = 0，错误率 = 0%。

> **注意**：P50/P90/P95/P99 的「四轮平均」仅用于比较各轮稳定性的简单均值，不能解释为 50,297 个请求合并后的总体 percentile。如需总体 percentile，应合并 JTL 后重新计算。

---

## 九、阶梯压测结果

| 指标 | 100 threads | 125 threads | 150 threads | 200 threads |
|------|-------------|-------------|-------------|-------------|
| Requests | 50,297 (4 轮累计) | 12,321 | 11,326 | 11,085 |
| Errors | 0 | 0 | 0 | 0 |
| Throughput (req/s) | **208.68** | **204.01** | **186.82** | **182.83** |
| Avg (ms) | **439.85** | **550.86** | **701.18** | **910.81** |
| P50 (ms) | **445** | **586** | **756** | **947** |
| P90 (ms) | **568.6** | **705** | **977** | **1405.4** |
| P95 (ms) | **621.1** | **732** | **1041** | **1701** |
| P99 (ms) | **723.8** | **772** | **1165** | **2318.14** |
| Min (ms) | — | 14 | 17 | 18 |
| Max (ms) | — | 854 | 1212 | 2634 |
| Error Rate | 0% | 0% | 0% | 0% |

> 100 threads 数据为四轮平均；125/150/200 为单次运行结果。

---

## 十、容量分析

在当前单机测试环境、Redis 热缓存、单次返回 1000 条中奖记录场景下：

- **100 并发附近**：表现出较高吞吐效率，Throughput ≈ 209 req/s，P95 ≈ 621 ms。
- **125 并发**：并发增加 25%，但吞吐未提升（≈ 204 req/s），Avg 和 percentile 开始上升。**开始出现边际收益下降**。
- **150 并发**：Throughput 降至 ≈ 187 req/s，P95 超过 1 秒。**进入明显性能退化/请求排队区**。
- **200 并发**：Throughput 保持较低水平（≈ 183 req/s），P95 ≈ 1.7 s，P99 ≈ 2.3 s。**更严重的排队/饱和现象**。

**准确结论**：在当前单机测试环境、Redis 热缓存、单次返回 1000 条中奖记录场景下，100 并发附近表现出较高吞吐效率；125 并发开始出现边际收益下降，150 并发以后出现明显性能退化。

> 以下结论未经当前实验严格证明，**不应据此推断**：系统最大并发只有 100、系统 QPS 上限为 220、Redis QPS 为 220、生产环境性能等于这些数字。

---

## 十一、复现命令

### 参数化 JMeter 示例

以 100 并发为例：

```powershell
& "G:\apache-jmeter-5.5\apache-jmeter-5.5\bin\jmeter.bat" `
  -n `
  -t "benchmark\jmeter\winning-records-warm-cache.jmx" `
  -Jthreads=100 `
  -Jrampup=10 `
  -Jduration=60 `
  -JactivityId=<ACTUAL_ID> `
  -l "benchmark\results\winning-records-warm-100t.jtl" `
  -e `
  -o "benchmark\results\winning-records-warm-100t-report"
```

### 阶梯参数组合

| 并发数 | threads | rampup | duration |
|--------|---------|--------|----------|
| 100 | 100 | 10 | 60 |
| 125 | 125 | 12 | 60 |
| 150 | 150 | 15 | 60 |
| 200 | 200 | 20 | 60 |

> 正式压测前必须确认 Redis 热缓存存在：
> ```sql
> -- 在宿主机执行
> docker exec lottery-redis redis-cli EXISTS WINNING_RECORDS_<ACTUAL_ID>
> ```
> 返回值必须为 `1`。

---

## 十二、结果文件

`benchmark/results/` 目录下的 JTL 与 HTML Report 文件：

| 模式 | JTL 文件 | HTML Report |
|------|---------|-------------|
| 100t | `winning-records-warm-100t.jtl` | `winning-records-warm-100t-report/` |
| 100t-run2 | `winning-records-warm-100t-run2.jtl` | `winning-records-warm-100t-run2-report/` |
| 100t-run3 | `winning-records-warm-100t-run3.jtl` | `winning-records-warm-100t-run3-report/` |
| 100t-run4 | `winning-records-warm-100t-run4.jtl` | `winning-records-warm-100t-run4-report/` |
| 125t | `winning-records-warm-125t.jtl` | `winning-records-warm-125t-report/` |
| 150t | `winning-records-warm-150t.jtl` | `winning-records-warm-150t-report/` |
| 200t | `winning-records-warm-200t.jtl` | `winning-records-warm-200t-report/` |

各 HTML report 目录中包含 `statistics.json`，记录完整统计指标。

---

## 十三、测试限制

1. **单机环境**：当前为 Windows 单机开发环境，JMeter、Spring Boot、MySQL、Docker Redis 均运行在本地机器，存在资源竞争，不代表生产部署性能。

2. **CPU/GC/线程池未监控**：未进行 CPU、GC、线程池、Redis CPU、网络带宽等系统级 profiling，因此可以定位性能退化区间，但不能单凭这些数据断言最终瓶颈具体位于哪一组件。

3. **仅覆盖 Cache Hit 路径**：当前测试只针对中奖记录查询热缓存路径（Cache-Aside），未覆盖 Cache Miss、写操作、冷缓存等场景。

4. **响应体较大**：单请求返回 1000 条数据（≈ 393 KB），结果同时受到 JSON 序列化和网络传输影响。

5. **Cache Hit 验证方式**：基于 Redis key 存在、TTL 未刷新、STRLEN 不变及代码路径确认，未使用 Redis MONITOR 或 DB query count / general log 进行独立动态追踪。可以确认 Cache Hit 功能链路符合预期，但不能证明「数据库绝对没有执行任何查询」。

6. **非生产 SLA**：当前结果用于开发环境 benchmark 和容量趋势分析，不是生产 SLA 或承诺。

7. **动态 activityId**：每次 reseed 后 activityId 会变化，所有命令中的 `<ACTUAL_ID>` 必须替换为实际查询值，禁止硬编码。

---

## 十四、文件清单

| 文件路径 | 用途 |
|----------|------|
| `benchmark/sql/cleanup-winning-records.sql` | 清理 benchmark 数据 |
| `benchmark/generated/seed-winning-records.generated.sql` | 加密后的 seed 数据（唯一有效 seed） |
| `benchmark/sql/verify-winning-records.sql` | 验证 benchmark 数据完整性 |
| `benchmark/tools/BenchmarkSqlGenerator.java` | 加密数据生成工具（从 DATA_AES_KEY 环境变量读取密钥） |
| `benchmark/jmeter/winning-records-warm-cache.jmx` | JMeter 参数化测试计划 |
| `benchmark/results/` | JTL 结果与 HTML Report |