-- 统一连接字符集，避免中文注释被按 latin1 存成乱码
SET NAMES utf8mb4;

-- ============================================================
-- 0.0.9：成衣厂模具费。
--        1. 新表 factory_mold_fee：按「成衣厂 + 开模日期」记录模具费
--           （用户垫付的开模钱，开了模没做货也要向厂方收），可存模具图片；
--        2. 结算快照明细 factory_bill_settlement_item 加 fee_type
--           （0 计件账单 / 1 模具费），结算与导出时自动带上。
-- 执行前提：已备份数据库（deploy/backup-mysql.sh）。
-- ============================================================

-- 1. 成衣厂模具费表
CREATE TABLE IF NOT EXISTS `factory_mold_fee` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '模具费ID',
  `factory_id` int NOT NULL COMMENT '成衣厂ID',
  `mold_name` varchar(64) DEFAULT NULL COMMENT '模具名称，如「后袋压花模具」',
  `style_number` varchar(32) DEFAULT NULL COMMENT '款式编号（可选，有的模具不对应具体款）',
  `fee` decimal(12,2) NOT NULL COMMENT '模具费金额',
  `mold_date` date DEFAULT NULL COMMENT '开模日期',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '0 未结算 1 已结算',
  `image_path` varchar(255) DEFAULT NULL COMMENT '模具图片访问路径，如 /lemonLedgerImages/moldFee/3/xxx.png',
  `version` int DEFAULT '0' COMMENT '版本号',
  `created_date` date NOT NULL COMMENT '创建日期',
  `updated_date` date DEFAULT NULL COMMENT '更新时间',
  `flag` tinyint(1) NOT NULL DEFAULT '0' COMMENT '删除标记 0正常 1删除',
  `remark` varchar(255) DEFAULT NULL COMMENT '备注',
  PRIMARY KEY (`id`),
  KEY `idx_mold_fee_factory` (`factory_id`, `flag`),
  KEY `idx_mold_fee_mold_date` (`mold_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='成衣厂模具费表';

-- 2. 结算快照明细加费用类型与模具费关联（0 计件账单 / 1 模具费）
ALTER TABLE `factory_bill_settlement_item`
  ADD COLUMN `fee_type` tinyint NOT NULL DEFAULT '0' COMMENT '费用类型 0计件账单 1模具费' AFTER `amount`,
  ADD COLUMN `mold_fee_id` bigint DEFAULT NULL COMMENT '模具费ID（fee_type=1 时）' AFTER `fee_type`,
  ADD COLUMN `mold_date` date DEFAULT NULL COMMENT '开模日期快照（fee_type=1 时）' AFTER `mold_fee_id`;
