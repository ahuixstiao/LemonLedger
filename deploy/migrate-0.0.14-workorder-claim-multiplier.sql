SET NAMES utf8mb4;
-- 0.0.14：记录工单认领倍数。勾选数量 ×2 只翻倍工单可认领/计薪数量，
-- 成衣厂账单数量与金额始终按基础数量计算。历史工单默认 1 倍，不改历史账单。
-- 上线前先备份数据库。

ALTER TABLE job_work_order
  ADD COLUMN claim_multiplier tinyint unsigned NOT NULL DEFAULT 1
    COMMENT '认领倍数：1不翻倍；2仅工单可认领数量×2（账单不翻倍）' AFTER quantity,
  ADD CONSTRAINT chk_job_work_order_claim_multiplier CHECK (claim_multiplier IN (1, 2));
