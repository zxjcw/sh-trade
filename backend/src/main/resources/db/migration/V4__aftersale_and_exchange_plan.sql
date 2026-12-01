-- =========================================================
-- V4：售后原因落库 + 2 人置换方案持久化第二方意向
-- 1) trade_order 增加售后原因列：卖家拒绝售后转仲裁时，把原因带入仲裁举证
-- 2) 放宽 ck_plan_participants：2 人环允许写 intent_b_id，
--    不再依赖实时反查配对意向（历史方案仍兼容反查逻辑）
-- =========================================================

ALTER TABLE trade_order
  ADD COLUMN after_sale_reason VARCHAR(500) NULL COMMENT '售后原因/举证' AFTER after_sale_status;

ALTER TABLE exchange_plan
  DROP CHECK ck_plan_participants;

ALTER TABLE exchange_plan
  ADD CONSTRAINT ck_plan_participants CHECK (
    (ring_type = 2 AND intent_c_id IS NULL)
    OR
    (ring_type = 3 AND intent_b_id IS NOT NULL AND intent_c_id IS NOT NULL)
  );
