-- =========================================================
-- V4：修正支付流水的账户标识语义
--
-- V1 的唯一键只有 (order_no, payment_type, account_identifier)，
-- 平台账户号 1 会与 user_id=1 撞号。这里把 account_type 纳入唯一键，
-- 平台流水统一使用真实的 platform_account.account_no = 1。
-- =========================================================

ALTER TABLE payment_record
  DROP INDEX uk_payment_order_type_account,
  ADD UNIQUE KEY uk_payment_order_type_account
    (order_no, payment_type, account_type, account_identifier);

UPDATE payment_record
   SET account_identifier = 1
 WHERE account_type = 'platform'
   AND account_identifier = 0;
