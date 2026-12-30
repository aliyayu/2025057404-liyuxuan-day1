-- =====================================================================
-- day03/variants/02_infeasible_fixed_cd.sql
-- 无解快照：C 只保留 P2，D 只保留 P3，A、B 原样保留
-- 候选数：A 3 + B 1 + C 1 + D 1 = 6（四个教学班全部在库，未丢失任何班）
-- 预期：B→P1、C→P2、D→P3 各自唯一；A 的 P1 撞 B 教师、P2 撞 C 行政班、P3 撞 D 教室
-- =====================================================================
DELETE ss
FROM section_slot ss
         JOIN section s ON s.id = ss.section_id
         JOIN slot sl ON sl.id = ss.slot_id
         JOIN term t ON t.id = s.term_id
WHERE t.term_code = 'T26F'
  AND ((s.code = 'C' AND sl.slot_code = 'MON-P3')
    OR (s.code = 'D' AND sl.slot_code = 'MON-P2'));