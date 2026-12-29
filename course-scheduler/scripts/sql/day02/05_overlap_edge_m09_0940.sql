-- =====================================================================
-- day02/05_overlap_edge_m09_0940.sql：D2-02 端点边界变体（冻结前执行）
-- 与 04 相同，但新增时段 MON-P1B 改为 09:40–11:00，与 M01 的 08:00–09:40 首尾相接。
-- 左闭右开区间不重叠：M01 与 M09 应全部通过（教师/教室/行政班均无冲突），用于真实接口对照。
-- =====================================================================

UPDATE section s
JOIN term t ON t.id = s.term_id
JOIN teacher te ON te.id = s.teacher_id
SET s.teacher_id = (SELECT id FROM teacher WHERE teacher_no = 'T09')
WHERE t.term_code = 'T26F'
  AND s.code = 'E04';

INSERT INTO slot (term_id, slot_code, day_of_week, period_code, start_time, end_time)
SELECT t.id, 'MON-P1B', 1, 'P1B', '09:40:00', '11:00:00'
FROM term t
WHERE t.term_code = 'T26F';

INSERT INTO section (term_id, code, course_id, teacher_id, category, cohort_id, capacity, taken_count, room_type)
SELECT t.id, 'M09', c.id, te.id, 'REQUIRED', co.id, 25, 0, 'NORMAL'
FROM term t
         JOIN course c ON c.course_code = 'C101'
         JOIN teacher te ON te.teacher_no = 'T01'
         JOIN cohort co ON co.term_id = t.id AND co.cohort_code = 'G01'
WHERE t.term_code = 'T26F';

INSERT INTO section_slot (section_id, slot_id, penalty)
SELECT sec.id, sl.id, 0
FROM term t
         JOIN section sec ON sec.term_id = t.id AND sec.code = 'M09'
         JOIN slot sl ON sl.term_id = t.id AND sl.slot_code = 'MON-P1B'
WHERE t.term_code = 'T26F';

SELECT sec.code, sl.slot_code, sl.start_time, sl.end_time
FROM section sec
         JOIN term t ON t.id = sec.term_id
         JOIN section_slot ss ON ss.section_id = sec.id
         JOIN slot sl ON sl.id = ss.slot_id
WHERE t.term_code = 'T26F' AND sec.code IN ('M01', 'M09')
ORDER BY sec.code;