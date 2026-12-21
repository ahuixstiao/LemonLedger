-- LemonLedger 0.0.19：允许同一笔工厂账单由一张主工单计费，其他同批工单只关联、不重复计费。
-- 历史已生成的自动账单保持原归属（billing_parent_id 为空）；仅新增关联列和查询索引。
ALTER TABLE `job_work_order`
  ADD COLUMN `billing_parent_id` bigint DEFAULT NULL
    COMMENT '共用账单的主工单ID；NULL表示未关联或本工单为计费主工单' AFTER `piece_rate_id`,
  ADD INDEX `idx_job_work_order_billing_parent` (`billing_parent_id`);
