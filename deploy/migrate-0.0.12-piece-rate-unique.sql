SET NAMES utf8mb4;

-- ============================================================
-- 0.0.12：计件单价判重的数据库兜底唯一索引（只约束未删除行）
-- 应用层已做判重，这里用生成列 active_flag 建唯一索引：
--   flag = 0 的正常行 → active_flag = 0，同一组合不能重复；
--   flag = 1 的已删除行 → active_flag = NULL，MySQL 唯一索引不约束 NULL，
--   因此历史上被逻辑删除的重复数据不受影响，反复「新增-删除-新增-删除」也不会冲突。
-- 执行前提：已备份数据库（deploy/backup-mysql.sh）。
-- ============================================================

-- 1. 成衣厂计件单价：同一款式 + 同一工作类型只允许一条未删除记录
ALTER TABLE factory_piece_rate
    ADD COLUMN active_flag tinyint GENERATED ALWAYS AS (IF(flag = 0, 0, NULL)) STORED
        COMMENT '仅用于唯一约束：未删除=0，已删除=NULL',
    ADD UNIQUE KEY uk_factory_piece_rate_style_category (style_id, category_id, active_flag);

-- 2. 员工计件单价：同一工作方式 + 同一工作类型只允许一条未删除记录
ALTER TABLE job_piece_rate
    ADD COLUMN active_flag tinyint GENERATED ALWAYS AS (IF(flag = 0, 0, NULL)) STORED
        COMMENT '仅用于唯一约束：未删除=0，已删除=NULL',
    ADD UNIQUE KEY uk_job_piece_rate_mode_category (mode_id, category_id, active_flag);

-- 3. 校验：两个唯一索引都已建立
SELECT COUNT(*) AS factory_piece_rate_uq
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'factory_piece_rate'
  AND index_name = 'uk_factory_piece_rate_style_category';
SELECT COUNT(*) AS job_piece_rate_uq
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'job_piece_rate'
  AND index_name = 'uk_job_piece_rate_mode_category';
