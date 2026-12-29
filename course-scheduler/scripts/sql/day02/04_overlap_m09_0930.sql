-- =====================================================================
-- day02/04_overlap_m09_0930.sql：D2-02 重叠时段 + 跨校区教师变体（冻结前执行）
-- 在 T09 变体基础上新增一个周一 09:30–11:00 的时段 MON-P1B，
-- 并新增必修班 M09（C101 高等数学，T01，G01，普通教室 25 座），候选为 MON-P1B。
-- 与主线 M01（C101/T01/G01/MON-P1 08:00–09:40/E101 普通 60 座）共同安排到 E101，
-- 两节课共享教师 T01、教室 E101、行政班 G01，重叠 10 分钟，应报三类冲突。
-- 说明：同一份副本中也把 E04 的教师改为 T09，满足“加入重叠时段和跨校区教师再冻结”。
-- =====================================================================

UPDATE section s
JOIN term t ON t.id = s.term_id
JOIN teacher te ON te.id = s.teacher_id
SET s.teacher_id = (SELECT id FROM teacher WHERE teacher_no = 'T09')
WHERE t.term_code = 'T26F'
  AND s.code = 'E04';

INSERT INTO slot (term_id, slot_code, day_of_week, period_code, start_time, end_time)
SELECT t.id, 'MON-P1B', 1, 'P1B', '09:30:00', '11:00:00'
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

SELECT sec.code, c.course_code, te.teacher_no, co.cohort_code, sl.slot_code, sl.start_time, sl.end_time
FROM section sec
         JOIN term t ON t.id = sec.term_id
         JOIN course c ON c.id = sec.course_id
         JOIN teacher te ON te.id = sec.teacher_id
         JOIN cohort co ON co.id = sec.cohort_id
         JOIN section_slot ss ON ss.section_id = sec.id
         JOIN slot sl ON sl.id = ss.slot_id
WHERE t.term_code = 'T26F' AND sec.code IN ('M01', 'M09')
ORDER BY sec.code;