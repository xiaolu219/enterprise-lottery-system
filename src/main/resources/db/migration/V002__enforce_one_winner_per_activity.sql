-- 同一活动中，一个用户只能中奖一次。
--
-- 正式执行迁移前必须检查历史重复数据：
--
-- SELECT activity_id, winner_id, COUNT(*) AS duplicate_count
-- FROM winning_record
-- GROUP BY activity_id, winner_id
-- HAVING COUNT(*) > 1;
--
-- 上述查询必须返回空结果，否则应先人工处理重复记录。

ALTER TABLE winning_record
    DROP INDEX uk_w_a_p_id;

ALTER TABLE winning_record
    ADD UNIQUE INDEX uk_activity_winner (
        activity_id,
        winner_id
    );