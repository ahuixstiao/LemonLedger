-- LemonLedger 0.0.18：结算明细保存费用日期快照，用于逐张账单加日期并按日期、床号排序。
-- 上线前先执行 deploy/backup-mysql.sh。只新增快照列并从原账单/开模记录回填，不改金额或状态。
ALTER TABLE `factory_bill_settlement_item`
  ADD COLUMN `item_date` date DEFAULT NULL COMMENT '费用日期快照：计件账单取账单日期，模具费取开模日期' AFTER `mold_date`;

-- 已有计件明细逐条对应原账单日期；即使账单后来被逻辑删除也保留原记录日期。
UPDATE `factory_bill_settlement_item` i
JOIN `factory_bill` b ON b.`id` = i.`bill_id`
SET i.`item_date` = b.`created_date`
WHERE i.`fee_type` = 0
  AND i.`item_date` IS NULL;

-- 模具费明细的费用日期就是开模日期。
UPDATE `factory_bill_settlement_item`
SET `item_date` = `mold_date`
WHERE `fee_type` = 1
  AND `item_date` IS NULL
  AND `mold_date` IS NOT NULL;

-- 上线后业务校验：有效计件明细应全部有费用日期；返回 0 行。
-- SELECT i.id, i.settlement_id, i.bill_id FROM factory_bill_settlement_item i
-- WHERE i.flag = 0 AND i.fee_type = 0 AND i.item_date IS NULL;
