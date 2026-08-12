-- ============================================================
-- LOCAL BENCHMARK ONLY
-- ============================================================
-- 用途：只读校验脚本，用于验证 seed 结果。
-- 安全：仅 SELECT / SHOW / EXPLAIN，不做任何写入。
--       不用于生产；不含真实用户数据；
--       可通过 cleanup-winning-records.sql 完整清理。
-- 环境：MySQL 8.0.42（数据库 lottery_system）
-- ============================================================

-- ------------------------------------------------------------
-- 0. 专用 Benchmark marker（与 seed / cleanup 脚本保持一致）
-- ------------------------------------------------------------
SET @bm_activity_name = '__BENCHMARK_REDIS_WINNING_RECORDS__';
SET @bm_prize_name    = '__BENCHMARK_REDIS_PRIZE__';
SET @bm_filler_prefix = '__BENCHMARK_REDIS_FILLER_';

-- ------------------------------------------------------------
-- 1. 通过 benchmark activity_name 定位真实 ID（不硬编码自增 ID）
-- ------------------------------------------------------------
SET @benchmark_activity_id := (
    SELECT id
    FROM activity
    WHERE activity_name = @bm_activity_name
    LIMIT 1
);

SET @benchmark_prize_id := (
    SELECT id
    FROM prize
    WHERE name = @bm_prize_name
    LIMIT 1
);

SELECT @benchmark_activity_id AS benchmark_activity_id;

SELECT @benchmark_prize_id AS benchmark_prize_id;

-- ------------------------------------------------------------
-- 2. 全表总量检查（观察指标，不用于 Benchmark 正确性断言）
-- ------------------------------------------------------------
SELECT
    COUNT(*) AS total_winning_record_count
FROM winning_record;

-- ------------------------------------------------------------
-- 2b. Benchmark 数据总量（activity_name 口径 — 与 JOIN 口径交叉验证）
--     target 1000 + filler 9000 = 10000
-- ------------------------------------------------------------
SELECT
    (SELECT COUNT(*)
     FROM winning_record
     WHERE activity_name = @bm_activity_name)
    +
    (SELECT COUNT(*)
     FROM winning_record
     WHERE activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$'))
        AS benchmark_record_count_by_name;

-- ------------------------------------------------------------
-- 2c. Benchmark 数据总量（JOIN activity 口径 — 权威验证）
--     通过 winning_record.activity_id JOIN activity.id 归属
-- ------------------------------------------------------------
SELECT
    COUNT(*) AS benchmark_record_count_by_join
FROM winning_record wr
JOIN activity a ON wr.activity_id = a.id
WHERE a.activity_name = @bm_activity_name
   OR a.activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');

-- ------------------------------------------------------------
-- 3. target activity 记录数
--    期望：record_count = 1000，distinct winner_id = 1000
--          min = 900000000001，max = 900000001000
-- ------------------------------------------------------------
SELECT
    COUNT(*)                    AS target_record_count_by_name,
    COUNT(DISTINCT winner_id)   AS target_distinct_winner_count,
    MIN(winner_id)              AS target_min_winner_id,
    MAX(winner_id)              AS target_max_winner_id
FROM winning_record
WHERE activity_name = @bm_activity_name;

-- 3b. target 记录数（JOIN 权威口径 — 必须与 3 一致）
SELECT
    COUNT(*) AS target_record_count_by_join
FROM winning_record wr
JOIN activity a ON wr.activity_id = a.id
WHERE a.activity_name = @bm_activity_name;

-- ------------------------------------------------------------
-- 4. filler 记录数（期望 9000）
-- ------------------------------------------------------------
SELECT
    COUNT(*) AS filler_record_count_by_name
FROM winning_record
WHERE activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');

-- 4b. filler 记录数（JOIN 权威口径 — 必须与 4 一致）
SELECT
    COUNT(*) AS filler_record_count_by_join
FROM winning_record wr
JOIN activity a ON wr.activity_id = a.id
WHERE a.activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');

-- ------------------------------------------------------------
-- 5. filler activity 数量（期望 9）
-- ------------------------------------------------------------
SELECT
    COUNT(*) AS filler_activity_count
FROM activity
WHERE activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');

-- ------------------------------------------------------------
-- 6. 每个 filler activity 的记录数（JOIN 权威口径，期望各 1000）
-- ------------------------------------------------------------
SELECT
    a.activity_name,
    COUNT(wr.id) AS filler_activity_record_count
FROM activity a
JOIN winning_record wr
    ON wr.activity_id = a.id
WHERE a.activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$')
GROUP BY a.activity_name
ORDER BY a.activity_name;

-- ------------------------------------------------------------
-- 7. 数据一致性检查：winning_record.activity_name 是否与 activity 表一致
--    如果返回行，说明有 activity_name 写错的记录
-- ------------------------------------------------------------
SELECT
    wr.id,
    wr.activity_id,
    wr.activity_name AS wr_activity_name,
    a.activity_name  AS actual_activity_name
FROM winning_record wr
JOIN activity a ON wr.activity_id = a.id
WHERE wr.activity_name <> a.activity_name
  AND (a.activity_name = @bm_activity_name
       OR a.activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$'));

-- ------------------------------------------------------------
-- 8. EXPLAIN：确认 idx_activity_id 是否被优化器使用
--    直接使用已解析的 benchmark activity_id
--    不使用 FORCE INDEX / USE INDEX，观察优化器真实行为
-- ------------------------------------------------------------
EXPLAIN
SELECT *
FROM winning_record
WHERE activity_id = @benchmark_activity_id;

-- ------------------------------------------------------------
-- 9. 确认本次 Benchmark 数据是隔离的（不含真实用户）
-- ------------------------------------------------------------
SELECT
    COUNT(*) AS benchmark_only_record_count
FROM winning_record wr
JOIN activity a ON wr.activity_id = a.id
WHERE (a.activity_name = @bm_activity_name
       OR a.activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$'))
  AND wr.prize_name = @bm_prize_name;