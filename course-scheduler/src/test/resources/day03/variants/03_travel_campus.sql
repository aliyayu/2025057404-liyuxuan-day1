-- =====================================================================
-- day03/variants/03_travel_campus.sql
-- 通勤变体：机房 E201 移到西区；A 只能选 P2（删除 A 的 P1、P3 候选）
-- 预期：B 在周一 P1（西区机房）09:40 下课，A 在周一 P2（东区普通教室）10:00 开课；
--       两位共用张老师 T01，跨校区换场只有 20 分钟 < 30 分钟，返回 TRAVEL_GAP(20/30)
-- =====================================================================
UPDATE room SET campus = '西区' WHERE room_no = 'E201' AND room_type = 'LAB';

DELETE ss
FROM section_slot ss
         JOIN section s ON s.id = ss.section_id
         JOIN slot sl ON sl.id = ss.slot_id
         JOIN term t ON t.id = s.term_id
WHERE t.term_code = 'T26F'
  AND s.code = 'A'
  AND sl.slot_code IN ('MON-P1', 'MON-P3');