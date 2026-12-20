-- LemonLedger 0.0.16：账单保存成交单价快照，并校正已落快照明细的单价
-- 上线前先执行 deploy/backup-mysql.sh。只补价格快照，不改任何账单金额、结算金额或状态。
ALTER TABLE `factory_bill`
  ADD COLUMN `unit_price` decimal(12,4) NULL COMMENT '成交单价快照（元/件）' AFTER `piece_rate_id`;

-- 历史账单只有总金额 + 数量，以 bill / quantity 作为当时成交单价（保留 4 位）；
-- 之后调价只影响新的计费，旧账单的单价与金额保持一致。
UPDATE `factory_bill`
SET `unit_price` = CASE WHEN `quantity` > 0 THEN ROUND(`bill` / `quantity`, 4) ELSE 0 END
WHERE `unit_price` IS NULL;

ALTER TABLE `factory_bill`
  MODIFY COLUMN `unit_price` decimal(12,4) NOT NULL COMMENT '成交单价快照（元/件）';

-- 12 条历史有效快照的 price 是当前价，和落库 amount 除不出同一结果；用 amount / quantity
-- 还原导出当时的单价。只校正有效明细的 price，不触碰 amount、结算单头或已付记录。
UPDATE `factory_bill_settlement_item`
SET `price` = ROUND(`amount` / `quantity`, 4)
WHERE `flag` = 0 AND `fee_type` = 0 AND `quantity` > 0
  AND (`price` IS NULL OR ABS(`price` * `quantity` - `amount`) > 0.005);

-- 校验：应返回 0 行
-- SELECT id, settlement_id, quantity, price, amount FROM factory_bill_settlement_item
-- WHERE flag=0 AND fee_type=0 AND quantity>0 AND ABS(price*quantity-amount)>0.01;
