-- ============================================================
-- LOCAL BENCHMARK ONLY
-- ============================================================
-- 用途：清理本 Benchmark 实验产生的数据。
-- 安全：仅删除专用 Benchmark marker 命中的数据；
--       不 TRUNCATE、不 DROP、不修改任何非 Benchmark 数据。
--       不用于生产；不含真实用户数据。
-- 环境：MySQL 8.0.42（数据库 lottery_system）
-- ============================================================

-- ------------------------------------------------------------
-- 0. 专用 Benchmark marker（与 seed / verify 脚本保持一致）
-- ------------------------------------------------------------
SET @bm_activity_name = '__BENCHMARK_REDIS_WINNING_RECORDS__';
SET @bm_prize_name    = '__BENCHMARK_REDIS_PRIZE__';
SET @bm_filler_prefix = '__BENCHMARK_REDIS_FILLER_';

-- ------------------------------------------------------------
-- 1. 事务内清理，保证要么完整成功、要么不留下半套数据
-- ------------------------------------------------------------
START TRANSACTION;

-- 1.1 删除 Benchmark winning_record（target + filler，按 activity_name marker 定位）
--     filler 使用精确 REGEXP（下划线为普通字符，仅匹配 01~09）
DELETE FROM winning_record
WHERE activity_name = @bm_activity_name
   OR activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');

-- 1.2 删除 Benchmark activity（target + filler）
DELETE FROM activity
WHERE activity_name = @bm_activity_name
   OR activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$');

-- 1.3 删除 Benchmark prize
DELETE FROM prize
WHERE name = @bm_prize_name;

COMMIT;

-- ------------------------------------------------------------
-- 2. 清理后验证：Benchmark 数据必须全部为 0
-- ------------------------------------------------------------
SELECT
    (SELECT COUNT(*)
     FROM winning_record
     WHERE activity_name = @bm_activity_name
        OR activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$'))
        AS benchmark_winning_record_count,

    (SELECT COUNT(*)
     FROM activity
     WHERE activity_name = @bm_activity_name
        OR activity_name REGEXP CONCAT('^', @bm_filler_prefix, '0[1-9]__$'))
        AS benchmark_activity_count,

    (SELECT COUNT(*)
     FROM prize
     WHERE name = @bm_prize_name)
        AS benchmark_prize_count;