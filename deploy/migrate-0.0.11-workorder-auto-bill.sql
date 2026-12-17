SET NAMES utf8mb4;
-- 0.0.11：工单关联工厂计件项，并按工单自动生成、联动维护成衣厂账单。
-- 历史工单/手工账单保持 NULL，不自动补账；上线前先备份数据库。

-- 1. 工单记录所选计件项。新工单必填，历史工单允许为空。
ALTER TABLE job_work_order
  ADD COLUMN piece_rate_id int NULL COMMENT '工厂计件项ID；新工单自动记账使用，历史工单可为空' AFTER batch_id;
CREATE INDEX idx_job_work_order_piece_rate_id ON job_work_order(piece_rate_id);

-- 2. 账单记录来源工单。非空表示工单自动账单：只允许由来源工单联动修改/删除。
-- 唯一索引同时兜底“一张工单最多生成一张账单”；历史手工账单为 NULL，不受影响。
-- 工单/账单均为逻辑删除且保留关联，唯一值不会复用，避免误关联到已删除的历史账单。
ALTER TABLE factory_bill
  ADD COLUMN work_order_id int NULL COMMENT '来源工单ID；非空表示工单自动生成、只读且随工单联动' AFTER batch_id;
CREATE UNIQUE INDEX uk_factory_bill_work_order_id ON factory_bill(work_order_id);
