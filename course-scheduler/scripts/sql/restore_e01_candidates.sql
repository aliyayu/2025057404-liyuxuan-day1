-- =====================================================================
-- restore_e01_candidates.sql：补回 E01 的两条候选（周三 P2 罚 1 分），用于冻结失败后重试
-- 用法：在已执行 remove_e01_candidates.sql 的副本上执行
-- =====================================================================
INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, x.penalty
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'E01'
         JOIN (SELECT 'TUE-P2' AS slot_code, 0 AS penalty
               UNION ALL SELECT 'WED-P2', 1) x
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = x.slot_code
WHERE t.term_code = 'T26F'
  AND NOT EXISTS (SELECT 1
                  FROM section_slot ss
                  WHERE ss.section_id = sec.id AND ss.slot_id = sl.id);

SELECT sec.code, sl.slot_code, ss.penalty
FROM section sec
         JOIN section_slot ss ON ss.section_id = sec.id
         JOIN slot sl ON sl.id = ss.slot_id
         JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
WHERE sec.code = 'E01'
ORDER BY sl.day_of_week, sl.start_time;