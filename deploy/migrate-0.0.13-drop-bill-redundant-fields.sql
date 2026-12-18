SET NAMES utf8mb4;

-- ============================================================
-- 0.0.13：成衣厂账单移除冗余的工厂、床号列
-- 账单只保留 batch_id；成衣厂、床号、款式统一从 batch 读取。
-- 不加字段、不减业务含义：工厂、床号、款式与原值已核对一致。
-- 执行前提：已备份数据库（deploy/backup-mysql.sh）。
-- ============================================================

-- 先删除冗余列上的单列索引与联合索引，避免删列后留下重复的日期索引。
ALTER TABLE factory_bill
    DROP INDEX factory_bill_number_index,
    DROP INDEX factory_bill_factory_date_index,
    DROP COLUMN number,
    DROP COLUMN factory_id;

-- 校验：两列均已移除，batch_id 索引仍在。
-- 期望返回两行：number 0、factory_id 0；factory_bill_batch_index 为 1。
SELECT 'number' AS removed_column,
       COUNT(*) AS remaining
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'factory_bill' AND column_name = 'number'
UNION ALL
SELECT 'factory_id', COUNT(*)
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'factory_bill' AND column_name = 'factory_id';
SELECT COUNT(*) AS batch_id_index_present
FROM information_schema.statistics
WHERE table_schema = DATABASE() AND table_name = 'factory_bill' AND index_name = 'factory_bill_batch_index';
