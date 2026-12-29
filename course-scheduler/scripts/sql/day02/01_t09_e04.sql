-- =====================================================================
-- day02/01_t09_e04.sql：任务 2/3 的 T09 变体（冻结前执行）
-- 只把 E04 的授课教师由 T12 改为 T09；E01 原本就是 T09。
-- 配合 freeze_t26f.sql 冻结后，主线 12 班 / 13 条候选数量不变。
-- 预期：E04（西区 W101 等）与 E01 在 T09 名下产生跨校区通勤边界。
-- =====================================================================

UPDATE section s
JOIN term t ON t.id = s.term_id
JOIN teacher te ON te.id = s.teacher_id
SET s.teacher_id = (SELECT id FROM teacher WHERE teacher_no = 'T09')
WHERE t.term_code = 'T26F'
  AND s.code = 'E04';

SELECT s.code, te.teacher_no, te.name
FROM section s
         JOIN term t ON t.id = s.term_id
         JOIN teacher te ON te.id = s.teacher_id
WHERE t.term_code = 'T26F' AND s.code IN ('E01', 'E04')
ORDER BY s.code;