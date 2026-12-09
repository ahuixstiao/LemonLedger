SET NAMES utf8mb4;
-- 0.0.10：账单结清状态（需求：账单列表显示是否结清 + 结清筛选）
-- 1. factory_bill 加结算状态列
ALTER TABLE factory_bill ADD COLUMN settlement_status tinyint NOT NULL DEFAULT 0 COMMENT '结算状态 0未结清 1已结清';
CREATE INDEX idx_factory_bill_settlement_status ON factory_bill(settlement_status);

-- 2. 回填历史快照明细的 bill_id（此前导出查询漏了 fb.id，明细 bill_id 全为空）
--    按 厂 + 床号 + 款式 + 工种 + 金额 + 数量 + 结算区间日期 全字段匹配（上线前 dry-run 已验证 1558/1558 唯一命中、0 冲突）
UPDATE factory_bill_settlement_item i
JOIN factory_bill_settlement s ON s.id = i.settlement_id AND s.flag = 0
JOIN (
    SELECT fb.id AS bill_id, fb.factory_id, fb.number, fb.bill, fb.quantity, fb.created_date,
           fs.style_number, jc.category
    FROM factory_bill fb
    JOIN factory_piece_rate fq ON fq.id = fb.piece_rate_id AND fq.flag = 0
    JOIN factory_style fs ON fs.id = fq.style_id AND fs.flag = 0
    JOIN job_category jc ON jc.id = fq.category_id AND jc.flag = 0
    WHERE fb.flag = 0
) x ON x.factory_id = s.factory_id
   AND x.number = i.number
   AND x.style_number = i.style_number
   AND x.category = i.category
   AND x.bill = i.amount
   AND x.quantity = i.quantity
   AND x.created_date BETWEEN s.start_date AND s.end_date
SET i.bill_id = x.bill_id
WHERE i.fee_type = 0 AND i.flag = 0 AND i.bill_id IS NULL;

-- 3. 回填账单结算状态：出现在未作废且已结清的结算单明细里的账单 = 已结清
UPDATE factory_bill fb
SET fb.settlement_status = 1
WHERE fb.flag = 0
  AND EXISTS (
      SELECT 1
      FROM factory_bill_settlement_item i
      JOIN factory_bill_settlement s ON s.id = i.settlement_id AND s.flag = 0 AND s.status = 2
      WHERE i.flag = 0 AND i.fee_type = 0 AND i.bill_id = fb.id
  );
