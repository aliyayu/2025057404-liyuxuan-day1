-- =====================================================================
-- day03/variants/04_boundary_same_campus.sql
-- 自选边界（任务1 第四步）：在通勤变体基础上只改一次「机房所在校区」——把 E201 移回东区
-- 其余不变：A 只有 P2，E201 仍 40 座。换场仍只有 20 分钟，但同校区不检查通勤。
-- 预期：从 INFEASIBLE(20 分钟跨区) 变为 OPTIMAL，总罚分 7（A=P2 1 + B=P1 0 + C=P3 5 + D=P3 1）
-- =====================================================================
UPDATE room SET campus = '东区' WHERE room_no = 'E201' AND room_type = 'LAB';

DELETE ss
FROM section_slot ss
         JOIN section s ON s.id = ss.section_id
         JOIN slot sl ON sl.id = ss.slot_id
         JOIN term t ON t.id = s.term_id
WHERE t.term_code = 'T26F'
  AND s.code = 'A'
  AND sl.slot_code IN ('MON-P1', 'MON-P3');