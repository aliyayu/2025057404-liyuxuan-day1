-- =====================================================================
-- freeze_t26f.sql：把 T26F 标为已冻结（用于重建「冻结后」测试条件，模拟冻结接口成功后的状态）
-- 仅用于保存一份冻结后的测试副本；正常流程应调用 POST /api/terms/T26F/freeze
-- =====================================================================
UPDATE term SET frozen = 1 WHERE term_code = 'T26F';
SELECT term_code, phase, frozen FROM term WHERE term_code = 'T26F';