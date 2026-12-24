-- LemonLedger 0.0.20：工单补单时沿用已登记的手工账单，不重复生成、不重算原账单。
-- 仅新增关联列，不改任何历史工单、手工账单、金额或结算记录。
-- manual_bill_id 非空表示工单引用 factory_bill.id；原手工账单的 work_order_id 仍为空。
ALTER TABLE `job_work_order`
  ADD COLUMN `manual_bill_id` bigint DEFAULT NULL
    COMMENT '沿用的已登记手工账单ID；原账单不随工单修改、重算或删除' AFTER `billing_parent_id`,
  ADD INDEX `idx_job_work_order_manual_bill` (`manual_bill_id`);
