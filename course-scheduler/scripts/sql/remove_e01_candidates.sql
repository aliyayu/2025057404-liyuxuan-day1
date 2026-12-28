-- =====================================================================
-- remove_e01_candidates.sql：在独立副本中预置「E01 缺少两条候选」的冻结失败场景（仅测试脚本）
-- 用法：在 scheduler_test_b 上执行；恢复时使用 db-rebuild.ps1 重建
-- =====================================================================
DELETE ss
FROM section_slot ss
         JOIN section sec ON sec.id = ss.section_id
         JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
WHERE sec.code = 'E01';

SELECT sec.code, COUNT(ss.id) AS candidate_count
FROM section sec
         JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
         LEFT JOIN section_slot ss ON ss.section_id = sec.id
WHERE sec.code = 'E01'
GROUP BY sec.code;