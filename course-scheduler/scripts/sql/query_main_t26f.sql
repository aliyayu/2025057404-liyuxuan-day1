-- =====================================================================
-- query_main_t26f.sql：课堂验收展示用查询（只读）
-- 1) 教务员主表：T26F 的 C201 数据库实验，按教学班和星期排序（预期 3 行）
-- 2) 详情：E01 的两条候选
-- =====================================================================

-- 1) 数据库实验 C201 的三个「教学班-候选时段」行
SELECT c.course_code AS course_code,
       c.name        AS course_name,
       sec.code      AS section_code,
       te.teacher_no AS teacher_no,
       CONCAT(CASE sl.day_of_week WHEN 1 THEN '周一' WHEN 2 THEN '周二' WHEN 3 THEN '周三'
                                  WHEN 4 THEN '周四' WHEN 5 THEN '周五' END, ' ', sl.period_code) AS candidate_slot,
       DATE_FORMAT(sl.start_time, '%H:%i') AS start_time,
       DATE_FORMAT(sl.end_time, '%H:%i')   AS end_time,
       ss.penalty    AS penalty
FROM section sec
         JOIN term t ON t.id = sec.term_id AND t.term_code = 'T26F'
         JOIN course c ON c.id = sec.course_id AND c.course_code = 'C201'
         JOIN teacher te ON te.id = sec.teacher_id
         JOIN section_slot ss ON ss.section_id = sec.id
         JOIN slot sl ON sl.id = ss.slot_id
ORDER BY sec.code, sl.day_of_week, sl.start_time;

-- 2) 从 S001 查到必修教学班
SELECT s.student_no, co.cohort_code, sec.code AS required_section, c.course_code, c.name AS course_name, c.credits
FROM student s
         JOIN cohort co ON co.id = s.cohort_id
         JOIN term t ON t.id = co.term_id AND t.term_code = 'T26F'
         JOIN section sec ON sec.cohort_id = co.id AND sec.term_id = t.id AND sec.category = 'REQUIRED'
         JOIN course c ON c.id = sec.course_id
WHERE s.student_no = 'S001';