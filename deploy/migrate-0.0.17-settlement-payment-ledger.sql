-- LemonLedger 0.0.17：结算单付款流水 + 显式整笔反结算（只追加）
-- 上线前先执行 deploy/backup-mysql.sh。
CREATE TABLE IF NOT EXISTS `factory_bill_settlement_payment` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '流水主键',
  `settlement_id` bigint NOT NULL COMMENT '所属结算单ID',
  `entry_type` tinyint NOT NULL COMMENT '1 付款，2 反结算',
  `amount` decimal(12,2) NOT NULL COMMENT '对已付金额的影响：付款为正、反结算为负',
  `paid_date` date NOT NULL COMMENT '付款日期；反结算为反结算当天',
  `remark` varchar(255) DEFAULT NULL COMMENT '付款备注；反结算时必填原因',
  `reversed_payment_id` bigint DEFAULT NULL COMMENT '被反结算的原付款流水ID；仅反结算行非空',
  `operator_id` varchar(64) DEFAULT NULL COMMENT '登记人后台账号ID',
  `operator_name` varchar(128) DEFAULT NULL COMMENT '登记人姓名快照',
  `created_at` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '追加时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_payment_reversed` (`reversed_payment_id`),
  KEY `idx_payment_settlement` (`settlement_id`, `id`),
  CONSTRAINT `chk_payment_entry` CHECK (
    (`entry_type` = 1 AND `amount` > 0 AND `reversed_payment_id` IS NULL)
    OR (`entry_type` = 2 AND `amount` < 0 AND `reversed_payment_id` IS NOT NULL AND CHAR_LENGTH(TRIM(`remark`)) > 0)
  )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='结算单付款与反结算只追加流水';

-- 历史已付余额逐单作为一笔期初记录回填，不虚构付款次数、不拆分金额、不补造流水。
-- 只回填未作废且有已付金额的结算单；历史流水日期优先用原 paid_date，原备注保留在原因里。
INSERT INTO `factory_bill_settlement_payment`
  (`settlement_id`, `entry_type`, `amount`, `paid_date`, `remark`, `reversed_payment_id`, `operator_id`, `operator_name`, `created_at`)
SELECT
  s.`id`,
  1,
  s.`paid_amount`,
  COALESCE(s.`paid_date`, s.`created_date`, CURDATE()),
  LEFT(CONCAT('历史已付余额回填', COALESCE(CONCAT('（原备注：', NULLIF(TRIM(s.`remark`), ''), '）'), '')), 255),
  NULL,
  'migration-0.0.17',
  '历史余额迁移',
  COALESCE(s.`updated_date`, s.`created_date`, CURDATE())
FROM `factory_bill_settlement` s
WHERE s.`flag` = 0
  AND s.`paid_amount` > 0
  AND NOT EXISTS (
    SELECT 1 FROM `factory_bill_settlement_payment` p WHERE p.`settlement_id` = s.`id`
  );

-- 上线后业务校验：有已付金额的结算单，流水合计必须等于头表 paid_amount；应返回 0 行。
-- SELECT s.id, s.paid_amount, COALESCE(SUM(p.amount), 0) ledger_paid
-- FROM factory_bill_settlement s LEFT JOIN factory_bill_settlement_payment p ON p.settlement_id = s.id
-- WHERE s.flag = 0 GROUP BY s.id, s.paid_amount HAVING s.paid_amount <> COALESCE(SUM(p.amount), 0);
