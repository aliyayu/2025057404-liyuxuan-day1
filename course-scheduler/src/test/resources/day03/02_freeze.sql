-- =====================================================================
-- day03/02_freeze.sql
-- 把四班测试库的 T26F 标为已冻结，保存一份「冻结后」测试副本。
-- 正常流程应调用 POST /api/terms/T26F/freeze；本脚本仅用于自动化测试与变体重建。
-- =====================================================================
UPDATE term SET frozen = 1 WHERE term_code = 'T26F';
SELECT term_code, phase, frozen FROM term WHERE term_code = 'T26F';